package cloud.debraighter.hexagon.sql;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

/** The contents of the files of every resource, which both builds share, each under the id of its item. */
record FileContents(Transactions connections) {
  private static final String NAME = "__hexagon_files";
  private static final String TABLE = Sql.name(NAME);

  static boolean exist(Sql sql) throws SQLException {
    return !sql.columns(NAME).isEmpty();
  }

  static void make(Sql sql) throws SQLException {
    sql.execute("create table if not exists " + TABLE + " (id varchar primary key, content " + sql.dialect().bytes() + ")");
  }

  /** Removes the contents of the files whose items a table holds, before the table goes. */
  static void forgetAll(Sql sql, String table, String key) throws SQLException {
    if (key.isEmpty() || !exist(sql)) return;
    sql.execute("delete from " + TABLE + " where id in (select cast(" + Sql.name(key) + " as varchar) from " + Sql.name(table) + ")");
  }

  /** Keeps the content of a new file in the transaction of its item. */
  void keep(String id, byte[] content) {
    try (Connection connection = connections.getConnection();
        PreparedStatement statement = connection.prepareStatement("insert into " + TABLE + " (id, content) values (?, ?)")) {
      statement.setString(1, id);
      statement.setBytes(2, content);
      statement.executeUpdate();
    } catch (SQLException e) {
      throw new IllegalStateException("The content of a file could not be kept: " + e.getMessage(), e);
    }
  }

  /** The content of a file, or null where it is gone. */
  byte[] of(String id) {
    try (Connection connection = connections.getConnection();
        PreparedStatement statement = connection.prepareStatement("select content from " + TABLE + " where id = ?")) {
      statement.setString(1, id);
      try (ResultSet found = statement.executeQuery()) {
        return found.next() ? found.getBytes(1) : null;
      }
    } catch (SQLException e) {
      throw new IllegalStateException("The content of a file could not be read: " + e.getMessage(), e);
    }
  }

  void forget(String id) {
    try (Connection connection = connections.getConnection();
        PreparedStatement statement = connection.prepareStatement("delete from " + TABLE + " where id = ?")) {
      statement.setString(1, id);
      statement.executeUpdate();
    } catch (SQLException e) {
      throw new IllegalStateException("The content of a file could not be removed: " + e.getMessage(), e);
    }
  }
}
