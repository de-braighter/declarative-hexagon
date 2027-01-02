package cloud.debraighter.hexagon.sql;

import cloud.debraighter.hexagon.Nested;
import com.fasterxml.jackson.databind.JsonNode;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** The statements that make and change tables, on one connection. */
record Sql(Connection connection, Dialect dialect) {
  static Sql on(Connection connection) throws SQLException {
    return new Sql(connection, Dialect.of(connection.getMetaData().getDatabaseProductName()));
  }

  static String name(String name) {
    return SqlStoreDelegate.quote(name);
  }

  /** Returns how many rows the statement has changed. */
  int execute(String sql, Object... parameters) throws SQLException {
    try (var statement = connection.prepareStatement(sql)) {
      for (int i = 0; i < parameters.length; i++) statement.setObject(i + 1, parameters[i]);
      statement.execute();
      return Math.max(statement.getUpdateCount(), 0);
    }
  }

  /** The first column of the first row. */
  long number(String sql) throws SQLException {
    try (var statement = connection.createStatement(); var rows = statement.executeQuery(sql)) {
      rows.next();
      return rows.getLong(1);
    }
  }

  boolean yes(String sql) throws SQLException {
    try (var statement = connection.createStatement(); var rows = statement.executeQuery(sql)) {
      return rows.next() && rows.getBoolean(1);
    }
  }

  /** The columns that a table has now, or none if there is no such table. */
  List<String> columns(String table) throws SQLException {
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

  /** The column of the primary key. */
  String key(String table) throws SQLException {
    try (var rows = connection.getMetaData().getPrimaryKeys(null, connection.getSchema(), table)) {
      return rows.next() ? rows.getString("COLUMN_NAME") : "";
    }
  }

  /** @param columns the type of the contract by column */
  void makeTable(String table, Map<String, String> columns, String id) throws SQLException {
    String definitions = columns.entrySet().stream()
        .map(column -> name(column.getKey()) + " " + dialect.column(column.getValue())).collect(Collectors.joining(", "));
    execute("create table if not exists " + name(table) + " (" + definitions + ", primary key (" + name(id) + "))");
  }

  void makeColumn(String table, String column, String type) throws SQLException {
    execute("alter table " + name(table) + " add column " + name(column) + " " + dialect.column(type));
  }

  void widen(String table, String column) throws SQLException {
    execute("alter table " + name(table) + " alter column " + name(column) + " set data type " + dialect.column("number"));
  }

  void renameTable(String table, String to) throws SQLException {
    execute("alter table " + name(table) + " rename to " + name(to));
  }

  void renameColumn(String table, String column, String to) throws SQLException {
    execute(dialect == Dialect.H2
        ? "alter table " + name(table) + " alter column " + name(column) + " rename to " + name(to)
        : "alter table " + name(table) + " rename column " + name(column) + " to " + name(to));
  }

  void drop(String table, String column) throws SQLException {
    if (column == null) FileContents.forgetAll(this, table, key(table));
    execute(column == null ? "drop table " + name(table) : "alter table " + name(table) + " drop column " + name(column));
  }

  long rows(String table) throws SQLException {
    return number("select count(*) from " + name(table));
  }

  /** How many rows have a value there. */
  long rows(String table, String column) throws SQLException {
    return number("select count(" + name(column) + ") from " + name(table));
  }

  int fill(String table, String column, Object value) throws SQLException {
    return execute("update " + name(table) + " set " + name(column) + " = ? where " + name(column) + " is null", value);
  }

  /** One statement, so that two texts may change places. */
  int replace(String table, String column, Map<String, String> texts) throws SQLException {
    List<Object> parameters = new ArrayList<>();
    StringBuilder cases = new StringBuilder();
    texts.forEach((old, now) -> {
      cases.append(" when ? then cast(? as varchar)");
      parameters.add(old);
      parameters.add(now);
    });
    parameters.addAll(texts.keySet());
    String marks = texts.keySet().stream().map(old -> "?").collect(Collectors.joining(", "));
    return execute("update " + name(table) + " set " + name(column) + " = case " + name(column) + cases + " end where "
        + name(column) + " in (" + marks + ")", parameters.toArray());
  }

  /** Whoever knows a version from before has to look again. */
  void renewRevisions(String table, String revision) throws SQLException {
    execute("update " + name(table) + " set " + name(revision) + " = " + dialect.unique());
  }

  /** @param type a type of the contract */
  static Object value(String type, JsonNode value) {
    return switch (type) {
      case "boolean" -> Boolean.valueOf(value.asText());
      case "integer", "number" -> new BigDecimal(value.asText());
      case "array", "object" -> Nested.text(value);
      default -> value.asText();
    };
  }
}
