package cloud.debraighter.hexagon.examples;

import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.UUID;

/**
 * A PostgreSQL to test with. The variable POSTGRES_URL holds its JDBC address, with user and password. The
 * tests that need it do not run without it.
 */
final class Postgres {
  static final String ADDRESS = "POSTGRES_URL";

  private Postgres() {}

  /** The address of a new schema, which is as good as a database of its own. */
  static String schema() {
    String address = System.getenv(ADDRESS);
    String schema = "test_" + UUID.randomUUID().toString().replace("-", "");
    try (var connection = DriverManager.getConnection(address); var statement = connection.createStatement()) {
      statement.execute("create schema " + schema);
    } catch (SQLException e) {
      throw new IllegalStateException(e);
    }
    return address + (address.contains("?") ? "&" : "?") + "currentSchema=" + schema;
  }

  /** How many messages the receivers of the application at this address have set aside. */
  static int setAside(String address) {
    try (var connection = DriverManager.getConnection(address); var statement = connection.createStatement();
        var rows = statement.executeQuery("select count(*) from \"__hexagon_set_aside\"")) {
      rows.next();
      return rows.getInt(1);
    } catch (SQLException e) {
      throw new IllegalStateException(e);
    }
  }
}
