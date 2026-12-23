package cloud.debraighter.hexagon.sql;

import cloud.debraighter.hexagon.Resource;
import cloud.debraighter.hexagon.Storage;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import javax.sql.DataSource;

/**
 * The tables of an application that has its database for itself. They follow the contract, see {@link Change}.
 *
 * <p>On PostgreSQL everything happens in one transaction. H2 ends a transaction with each change of a
 * table, so whoever uses it with a file has to change a copy.
 */
public class OwnTables implements Storage {
  /** Two locks of a schema. Starts wait for each other, and nothing changes while an instance runs. */
  private static final String START = "1751480423, hashtext(current_schema())";
  private static final String RUNNING = "1751480424, hashtext(current_schema())";

  private final DataSource dataSource;
  private final Consumer<String> says;
  /** Holds the locks of this start, and then that of a running instance. */
  private Connection running;
  private boolean prepared;
  /** What the database has recorded when this application started. */
  private Made made;

  /**
   * @param dataSource opens connections that nobody else gets later, because the locks belong to them
   * @param says hears what is worth knowing and does not stand in the way
   */
  public OwnTables(DataSource dataSource, Consumer<String> says) {
    this.dataSource = dataSource;
    this.says = says;
  }

  @Override
  public List<String> check(Path migrations, List<Resource> resources) {
    List<String> problems = new ArrayList<>();
    Map<String, Map<String, String>> types = new LinkedHashMap<>();
    for (Resource resource : resources) {
      resource.properties().forEach((property, schema) -> {
        String column = resource.columns().get(property);
        String type = Resource.type(schema);
        String other = types.computeIfAbsent(resource.table(), table -> new LinkedHashMap<>()).put(column, type);
        if (other != null && !other.equals(type)) {
          problems.add(resource.path() + ": the column " + resource.table() + "." + column + " has the type " + type + " here and "
              + other + " for another resource");
        }
      });
    }
    problems.addAll(new Migrations(migrations).check(resources));
    return problems;
  }

  /** Whether {@link #prepare} would change nothing. Only looks. */
  public boolean settled(Path migrations, List<Resource> resources) {
    try (Connection connection = dataSource.getConnection()) {
      Sql sql = Sql.on(connection);
      return Made.exists(sql) && Change.settled(Made.read(sql), new Migrations(migrations).entries(), resources);
    } catch (SQLException e) {
      throw failed(e);
    }
  }

  @Override
  public List<String> prepare(Path migrations, List<Resource> resources) {
    List<String> problems = new ArrayList<>();
    try {
      running = dataSource.getConnection();
      Sql sql = Sql.on(running);
      boolean shared = sql.dialect() == Dialect.POSTGRESQL;
      longNames(sql.dialect(), resources, problems);
      if (problems.isEmpty() && shared) sql.execute("select pg_advisory_lock(" + START + ")");
      if (problems.isEmpty()) follow(sql, shared, migrations, resources, problems);
      if (!problems.isEmpty()) close();
      return problems;
    } catch (SQLException | RuntimeException e) {
      close();
      throw e instanceof RuntimeException unexpected ? unexpected : failed((SQLException) e);
    }
  }

  private void follow(Sql sql, boolean shared, Path migrations, List<Resource> resources, List<String> problems) throws SQLException {
    running.setAutoCommit(false);
    prepared = true;
    Made.makeRecord(sql);
    made = Made.read(sql);
    List<Migrations.Entry> entries = new Migrations(migrations).entries();
    if (Change.settled(made, entries, resources)) return;
    if (shared && !sql.yes("select pg_try_advisory_xact_lock(" + RUNNING + ")")) {
      problems.add("The contract asks something else of the data, and another instance of the application still runs. Stop it first");
    } else {
      new Change(sql, made, resources, problems, says).run(entries);
      if (problems.isEmpty()) made = Made.read(sql);
    }
  }

  @Override
  public void commit() {
    try {
      running.commit();
      running.setAutoCommit(true);
      prepared = false;
      Sql sql = Sql.on(running);
      if (sql.dialect() == Dialect.POSTGRESQL) {
        sql.execute("select pg_advisory_lock_shared(" + RUNNING + ")");
        sql.execute("select pg_advisory_unlock(" + START + ")");
      } else {
        close();
      }
    } catch (SQLException e) {
      close();
      throw failed(e);
    }
  }

  /**
   * Lets a new connection to PostgreSQL work with the tables. As long as it is open, nobody changes them. While
   * there was none, somebody may have, and then this application knows the tables no longer.
   */
  public Connection join(Connection connection) throws SQLException {
    try {
      Sql sql = Sql.on(connection);
      sql.execute("select pg_advisory_lock_shared(" + RUNNING + ")");
      if (Made.read(sql).equals(made)) return connection;
      throw new SQLException("The database has been changed for another version of the application. Start this one again");
    } catch (SQLException | RuntimeException e) {
      connection.close();
      throw e;
    }
  }

  private static void longNames(Dialect dialect, List<Resource> resources, List<String> problems) {
    Migrations.wanted(resources).forEach((table, columns) -> {
      List<String> names = new ArrayList<>(columns.keySet());
      names.add(table);
      names.stream().filter(name -> !dialect.fits(name)).forEach(name ->
          problems.add("The name '" + name + "' is too long for the database"));
    });
  }

  private static IllegalStateException failed(SQLException e) {
    return new IllegalStateException("The tables could not be prepared: " + e.getMessage(), e);
  }

  @Override
  public void close() {
    if (running == null) return;
    try (Connection ending = running) {
      running = null;
      if (prepared) ending.rollback();
    } catch (SQLException e) {
      says.accept("The connection to the database did not end well: " + e.getMessage());
    }
  }
}
