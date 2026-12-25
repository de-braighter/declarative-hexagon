package cloud.debraighter.hexagon.examples;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.List;

/** What an application has made in its schema: the columns of its tables, their keys, and its record of them. */
final class SqlTables {
  private static final ObjectMapper JSON = new ObjectMapper();
  private static final String COLUMNS = """
      select table_name, column_name, data_type, collation_name from information_schema.columns
      where table_schema = current_schema() order by table_name, ordinal_position""";
  private static final String KEYS = """
      select usage.table_name, usage.column_name from information_schema.table_constraints constraints
      join information_schema.key_column_usage usage on usage.constraint_name = constraints.constraint_name
        and usage.table_schema = constraints.table_schema
      where constraints.table_schema = current_schema() and constraints.constraint_type = 'PRIMARY KEY'
      order by usage.table_name, usage.ordinal_position""";
  private static final List<String> RECORD = List.of(
      "select table_name, column_name, type, served from \"__hexagon_columns\" order by table_name, column_name",
      "select table_name, checked from \"__hexagon_tables\" order by table_name",
      "select position, name, fingerprint from \"__hexagon_migrations\" order by position",
      "select position, fingerprint, words, visited from \"__hexagon_words\" order by position",
      "select place, shape from \"__hexagon_shapes\" order by place");

  private SqlTables() {}

  /** Every connection that waits for its next statement, as a restart of the server or an administrator ends them. */
  private static final String END_IDLE = """
      select pg_terminate_backend(pid) from pg_stat_activity
      where pid <> pg_backend_pid() and datname = current_database() and state = 'idle' and backend_type = 'client backend'""";

  static void endIdleConnections(String address) throws SQLException {
    try (Connection connection = DriverManager.getConnection(address); var statement = connection.createStatement()) {
      statement.execute(END_IDLE);
    }
  }

  /** @param part such as b.c for the schema of that part, beside the schema of the address, or null for that one */
  static ObjectNode of(String address, String part) throws SQLException {
    ObjectNode tables = JSON.createObjectNode();
    try (Connection connection = DriverManager.getConnection(address)) {
      // The driver names the schema in quotes, so it is the one of that name exactly.
      if (part != null) connection.setSchema(connection.getSchema() + "-" + part);
      tables.set("columns", rows(connection, COLUMNS));
      tables.set("keys", rows(connection, KEYS));
      ArrayNode record = tables.putArray("record");
      for (String query : RECORD) record.add(rows(connection, query));
    }
    return tables;
  }

  /** Each row as one text of its values, joined by a space; null where a value is missing. */
  private static ArrayNode rows(Connection connection, String query) throws SQLException {
    ArrayNode rows = JSON.createArrayNode();
    try (var statement = connection.createStatement(); var result = statement.executeQuery(query)) {
      int width = result.getMetaData().getColumnCount();
      while (result.next()) {
        StringBuilder row = new StringBuilder();
        for (int column = 1; column <= width; column++) row.append(column == 1 ? "" : " ").append(result.getString(column));
        rows.add(row.toString());
      }
    } catch (SQLException missing) {
      if (!"42P01".equals(missing.getSQLState())) throw missing;
      rows.add("no such table");
    }
    return rows;
  }
}
