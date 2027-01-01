package cloud.debraighter.hexagon.sql;

import cloud.debraighter.hexagon.ConsecutiveNumber;
import cloud.debraighter.hexagon.Resource;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/**
 * Gives the items of a resource their consecutive numbers. It works in the transaction of the write, while no other one
 * of the resource is under way, so a write that fails gives its number back. Both builds share the table.
 */
final class Numbers {
  private static final String NAME = "__hexagon_numbers";
  private static final String TABLE = Sql.name(NAME);

  private final Resource resource;
  private final Transactions connections;

  Numbers(Resource resource, Transactions connections) {
    this.resource = resource;
    this.connections = connections;
  }

  static boolean exist(Sql sql) throws SQLException {
    return !sql.columns(NAME).isEmpty();
  }

  static void make(Sql sql) throws SQLException {
    sql.execute("create table if not exists " + TABLE + " (name varchar primary key, last bigint)");
  }

  boolean any() {
    return !resource.numbers().isEmpty();
  }

  /**
   * Puts in each number that the item has to have in its state. One that it had before stays, whatever a caller or a
   * hook brings along, and no other value gets through.
   *
   * @param before the item as it is stored, or null for a new one
   */
  void give(ObjectNode item, ObjectNode before) {
    resource.numbers().forEach((property, number) -> {
      JsonNode had = before == null ? null : before.get(property);
      if (had != null && !had.isNull()) item.set(property, had);
      else if (number.isDue(resource, item)) number.show(item, property, next(property, number, number.year(property, item)));
      else item.remove(property);
    });
  }

  private long next(String property, ConsecutiveNumber number, String year) {
    String column = resource.columns().get(property);
    String row = resource.table() + "." + column + (year == null ? "" : "." + year);
    try (Connection connection = connections.getConnection()) {
      Long kept = last(connection, row);
      long last = kept == null ? number.highest(shown(connection, column), year) : kept;
      long next = Math.max(last + 1, number.start());
      keep(connection, row, next, kept == null);
      return next;
    } catch (SQLException e) {
      throw new IllegalStateException("The next number could not be given: " + e.getMessage(), e);
    }
  }

  private static Long last(Connection connection, String row) throws SQLException {
    try (PreparedStatement statement = connection.prepareStatement("select last from " + TABLE + " where name = ?")) {
      statement.setString(1, row);
      try (var rows = statement.executeQuery()) {
        return rows.next() ? rows.getLong(1) : null;
      }
    }
  }

  /** Only the first number of a row looks at the items, which may come from before the application gave numbers. */
  private List<String> shown(Connection connection, String column) throws SQLException {
    String name = Sql.name(column);
    List<String> shown = new ArrayList<>();
    try (var statement = connection.createStatement();
        var rows = statement.executeQuery("select " + name + " from " + Sql.name(resource.table()) + " where " + name + " is not null")) {
      while (rows.next()) shown.add(rows.getString(1));
    }
    return shown;
  }

  private static void keep(Connection connection, String row, long last, boolean first) throws SQLException {
    String sql = first ? "insert into " + TABLE + " (last, name) values (?, ?)" : "update " + TABLE + " set last = ? where name = ?";
    try (PreparedStatement statement = connection.prepareStatement(sql)) {
      statement.setLong(1, last);
      statement.setString(2, row);
      statement.executeUpdate();
    }
  }
}
