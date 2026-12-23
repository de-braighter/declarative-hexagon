package cloud.debraighter.hexagon.sql;

import static java.util.stream.Collectors.joining;

import cloud.debraighter.hexagon.Resource;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import javax.sql.DataSource;

/**
 * The tables of an application, for all its resources together. They are made or compared once, before
 * any store is built.
 */
final class Tables {
  /** What the application has made: every column of every table, with its type in the contract. */
  private static final String RECORD = "__hexagon_columns";
  /** Two instances may start at once on PostgreSQL. This number is the lock that they wait for. */
  private static final long START_LOCK = 0x68657861676f6eL;

  private final DataSource dataSource;
  /** What the contract asks for: the type of the contract by column, by table. */
  private final Map<String, Map<String, String>> wanted = new TreeMap<>();
  /** The column that holds the id, by table. */
  private final Map<String, String> ids = new HashMap<>();
  private final List<String> problems = new ArrayList<>();
  private Dialect dialect;

  Tables(DataSource dataSource, List<Resource> resources) {
    this.dataSource = dataSource;
    for (Resource resource : resources) {
      Map<String, String> columns = wanted.computeIfAbsent(resource.table(), table -> new LinkedHashMap<>());
      ids.put(resource.table(), resource.columns().get("id"));
      resource.properties().forEach((property, schema) -> {
        String column = resource.columns().get(property);
        String type = Resource.type(schema);
        String other = columns.put(column, type);
        if (other != null && !other.equals(type)) {
          problems.add(resource.path() + ": column " + resource.table() + "." + column + " has the type " + type + " here and "
              + other + " for another resource");
        }
      });
      if (resource.tracksRevision()) columns.put(Resource.REVISION_COLUMN, "string");
    }
  }

  @FunctionalInterface
  private interface Work {
    void on(Connection connection) throws SQLException;
  }

  /** Makes the tables that are missing, and says nothing about the others. */
  List<String> makeMissing() {
    return inOneStep(connection -> {
      for (var table : wanted.entrySet()) {
        make(connection, table.getKey());
        if (table.getValue().containsKey(Resource.REVISION_COLUMN)) giveRevisions(connection, name(table.getKey()));
      }
    });
  }

  private void giveRevisions(Connection connection, String table) throws SQLException {
    String revision = name(Resource.REVISION_COLUMN);
    execute(connection, "alter table " + table + " add column if not exists " + revision + " " + dialect.column("string"));
    // Rows from before have no revision yet, and a caller could not name them.
    execute(connection, "update " + table + " set " + revision + " = '0' where " + revision + " is null");
  }

  /** Makes the tables in a new database. In any other one, the tables must be what the contract asks for. */
  List<String> makeOrCompare() {
    return inOneStep(connection -> {
      execute(connection, "create table if not exists " + name(RECORD)
          + " (table_name varchar, column_name varchar, type varchar, primary key (table_name, column_name))");
      Map<String, Map<String, String>> made = recorded(connection);
      if (!made.isEmpty()) {
        compare(made);
        checkThere(connection, made);
        return;
      }
      for (String table : wanted.keySet()) {
        if (!columns(connection, table).isEmpty()) {
          problems.add("The table '" + table + "' is there already, and not made by this application. Give the application a"
              + " database or a schema of its own, or another name for the table in the weave file");
        }
      }
      if (!problems.isEmpty()) return;
      for (String table : wanted.keySet()) {
        make(connection, table);
        record(connection, table);
      }
    });
  }

  private void compare(Map<String, Map<String, String>> made) {
    var names = new TreeSet<>(wanted.keySet());
    names.addAll(made.keySet());
    for (String table : names) {
      Map<String, String> before = made.get(table);
      Map<String, String> now = wanted.get(table);
      if (before == null) {
        problems.add("The contract needs the table '" + table + "', and the database does not have it");
      } else if (now == null) {
        problems.add("The database has the table '" + table + "', and the contract no longer knows it");
      } else {
        compare(table, before, now);
      }
    }
  }

  private void compare(String table, Map<String, String> before, Map<String, String> now) {
    var names = new TreeSet<>(now.keySet());
    names.addAll(before.keySet());
    for (String column : names) {
      String place = table + "." + column;
      if (!before.containsKey(column)) {
        problems.add("The contract needs the column " + place + ", and the database does not have it");
      } else if (!now.containsKey(column)) {
        problems.add("The database has the column " + place + ", and the contract no longer knows it");
      } else if (!before.get(column).equals(now.get(column))) {
        problems.add("The column " + place + " has the type " + before.get(column) + ", and the contract asks for " + now.get(column));
      }
    }
  }

  /** Somebody may have changed the tables by hand. */
  private void checkThere(Connection connection, Map<String, Map<String, String>> made) throws SQLException {
    for (var table : made.entrySet()) {
      List<String> there = columns(connection, table.getKey());
      table.getValue().keySet().stream().filter(column -> !there.contains(column)).forEach(column ->
          problems.add("The column " + table.getKey() + "." + column + " was made by this application, and somebody has removed it"));
    }
  }

  /** On PostgreSQL everything happens or nothing. H2 ends the transaction with each change of a table. */
  private List<String> inOneStep(Work work) {
    if (!problems.isEmpty()) return problems;
    try (Connection connection = dataSource.getConnection()) {
      dialect = Dialect.of(connection.getMetaData().getDatabaseProductName());
      checkNames();
      if (!problems.isEmpty()) return problems;
      connection.setAutoCommit(false);
      try {
        if (dialect == Dialect.POSTGRESQL) execute(connection, "select pg_advisory_xact_lock(" + START_LOCK + ")");
        work.on(connection);
        if (problems.isEmpty()) connection.commit(); else connection.rollback();
      } catch (SQLException | RuntimeException e) {
        connection.rollback();
        throw e;
      } finally {
        connection.setAutoCommit(true);
      }
      return problems;
    } catch (SQLException e) {
      throw new IllegalStateException("The tables could not be prepared: " + e.getMessage(), e);
    }
  }

  private void checkNames() {
    wanted.forEach((table, columns) -> {
      List<String> names = new ArrayList<>(columns.keySet());
      names.add(table);
      names.stream().filter(name -> !dialect.fits(name)).forEach(name ->
          problems.add("The name '" + name + "' is too long for the database"));
    });
  }

  private void make(Connection connection, String table) throws SQLException {
    String definitions = wanted.get(table).entrySet().stream()
        .map(column -> name(column.getKey()) + " " + dialect.column(column.getValue())).collect(joining(", "));
    execute(connection, "create table if not exists " + name(table) + " (" + definitions
        + ", primary key (" + name(ids.get(table)) + "))");
  }

  private void record(Connection connection, String table) throws SQLException {
    try (var insert = connection.prepareStatement("insert into " + name(RECORD) + " values (?, ?, ?)")) {
      for (var column : wanted.get(table).entrySet()) {
        insert.setString(1, table);
        insert.setString(2, column.getKey());
        insert.setString(3, column.getValue());
        insert.executeUpdate();
      }
    }
  }

  private static Map<String, Map<String, String>> recorded(Connection connection) throws SQLException {
    Map<String, Map<String, String>> made = new TreeMap<>();
    try (var statement = connection.createStatement();
        var rows = statement.executeQuery("select table_name, column_name, type from " + name(RECORD))) {
      while (rows.next()) {
        made.computeIfAbsent(rows.getString(1), table -> new TreeMap<>()).put(rows.getString(2), rows.getString(3));
      }
    }
    return made;
  }

  /** The columns that a table has now, or none if there is no such table. */
  private static List<String> columns(Connection connection, String table) throws SQLException {
    List<String> names = new ArrayList<>();
    try (var query = connection.prepareStatement(
        "select column_name from information_schema.columns where table_schema = ? and table_name = ?")) {
      query.setString(1, connection.getSchema());
      query.setString(2, table);
      try (var rows = query.executeQuery()) {
        while (rows.next()) names.add(rows.getString(1));
      }
    }
    return names;
  }

  private static void execute(Connection connection, String sql) throws SQLException {
    try (var statement = connection.createStatement()) {
      statement.execute(sql);
    }
  }

  private static String name(String name) {
    return SqlStoreDelegate.quote(name);
  }
}
