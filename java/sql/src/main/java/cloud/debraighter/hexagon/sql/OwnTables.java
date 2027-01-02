package cloud.debraighter.hexagon.sql;

import cloud.debraighter.hexagon.Resource;
import cloud.debraighter.hexagon.Storage;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.Duration;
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

  private static final Duration PATIENCE = Duration.ofMinutes(1);
  private static final String NOT_AVAILABLE = "55P03";
  private static final String OUTDATED =
      "The database has been changed for another version of the application. Start this one again";

  private final DataSource dataSource;
  private final Consumer<String> says;
  private final Duration patience;
  /** What the change has to say, once it has happened. */
  private final List<String> said = new ArrayList<>();
  /** Holds the locks of this start, and then that of a running instance. */
  private Connection running;
  private boolean prepared;
  /** What the database has recorded when this application started. */
  private Made made;
  /** Whether somebody has changed the tables for another version since then. */
  private volatile boolean outdated;

  /**
   * @param dataSource opens connections that nobody else gets later, because the locks belong to them
   * @param says hears what is worth knowing and does not stand in the way
   */
  public OwnTables(DataSource dataSource, Consumer<String> says) {
    this(dataSource, says, PATIENCE);
  }

  /** @param patience how long this start waits while another one works on the same tables */
  public OwnTables(DataSource dataSource, Consumer<String> says, Duration patience) {
    this.patience = patience;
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
      if (!Made.exists(sql) || !MessageTables.exist(sql) || !Numbers.exist(sql) || !FileContents.exist(sql)) return false;
      Made recorded = Made.read(sql);
      List<Migrations.Entry> entries = new Migrations(migrations).entries();
      return Change.settled(recorded, entries, resources) || Visit.isSettled(sql, recorded, entries, resources);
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
      if (problems.isEmpty() && shared) waitForOthers(sql, problems);
      if (problems.isEmpty()) followInTime(sql, shared, migrations, resources, problems);
      if (!problems.isEmpty()) close();
      return problems;
    } catch (SQLException | RuntimeException e) {
      close();
      throw e instanceof RuntimeException unexpected ? unexpected : failed((SQLException) e);
    }
  }

  /**
   * Every part of an application holds this lock until all are prepared. So a wait without an end could be one for
   * itself, and the database would not notice.
   */
  private void waitForOthers(Sql sql, List<String> problems) throws SQLException {
    sql.execute("set lock_timeout = " + patience.toMillis());
    try {
      sql.execute("select pg_advisory_lock(" + START + ")");
    } catch (SQLException e) {
      if (!NOT_AVAILABLE.equals(e.getSQLState())) throw e;
      problems.add("Another start still works on the same tables. If it is none of this application, two parts have the same database."
          + " Otherwise start this one again later");
      return;
    }
    sql.execute("reset lock_timeout");
  }

  private void followInTime(Sql sql, boolean shared, Path migrations, List<Resource> resources, List<String> problems)
      throws SQLException {
    try {
      follow(sql, shared, migrations, resources, problems);
    } catch (SQLException e) {
      if (!NOT_AVAILABLE.equals(e.getSQLState())) throw e;
      problems.add("The tables have to change, and somebody else reads or writes the tables for a long time, such as a backup."
          + " Start again when that has come to its end");
    }
  }

  private void follow(Sql sql, boolean shared, Path migrations, List<Resource> resources, List<String> problems) throws SQLException {
    running.setAutoCommit(false);
    prepared = true;
    // Whoever reads for a long time, such as a backup, holds back the change of a table, and that one everybody else.
    if (shared) sql.execute("set local lock_timeout = " + patience.toMillis());
    Made.makeRecord(sql);
    made = Made.read(sql);
    List<Migrations.Entry> entries = new Migrations(migrations).entries();
    if (Visit.isVisit(made, entries)) {
      visit(sql, shared, entries, resources, problems);
      return;
    }
    if (Change.settled(made, entries, resources)) return;
    if (shared && !sql.yes("select pg_try_advisory_xact_lock(" + RUNNING + ")")) {
      problems.add(STILL_RUNS);
    } else {
      new Change(sql, made, resources, problems, said::add).run(entries);
      if (problems.isEmpty()) made = Made.read(sql);
    }
  }

  private static final String STILL_RUNS =
      "The contract asks something else of the data, and another instance of the application still runs. Stop it first";

  /** An older version changes no table, see {@link Visit}. The first instance marks what it does not have. */
  private void visit(Sql sql, boolean shared, List<Migrations.Entry> entries, List<Resource> resources, List<String> problems)
      throws SQLException {
    Visit visit = new Visit(sql, made, entries, resources);
    problems.addAll(visit.problems());
    if (!problems.isEmpty() || visit.isMarked() && !visit.completesOwn()) return;
    if (shared && !sql.yes("select pg_try_advisory_xact_lock(" + RUNNING + ")")) {
      problems.add(STILL_RUNS);
      return;
    }
    Change change = new Change(sql, made, resources, problems, said::add);
    // What an even older version wrote since the entries that this one has, this one completes before it starts.
    change.completeVisits(entries);
    if (!problems.isEmpty()) return;
    change.checkEveryRow();
    if (!problems.isEmpty()) return;
    visit.mark();
    said.add(visit.says());
    made = Made.read(sql);
  }

  @Override
  public void commit() {
    try {
      running.commit();
      running.setAutoCommit(true);
      prepared = false;
      said.forEach(says);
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
      if (!outdated) says.accept(OUTDATED);
      outdated = true;
      throw new SQLException(OUTDATED);
    } catch (SQLException | RuntimeException e) {
      connection.close();
      throw e;
    }
  }

  /** False once somebody has changed the tables for another version, so that only a new start helps. */
  public boolean isCurrent() {
    return !outdated;
  }

  /** Refuses at once what no new connection can serve. */
  public void stillKnown() throws SQLException {
    if (outdated) throw new SQLException(OUTDATED);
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
