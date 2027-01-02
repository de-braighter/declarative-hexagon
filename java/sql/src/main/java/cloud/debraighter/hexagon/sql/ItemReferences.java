package cloud.debraighter.hexagon.sql;

import cloud.debraighter.hexagon.ItemReference;
import cloud.debraighter.hexagon.Problem;
import cloud.debraighter.hexagon.Resource;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * What a store asks of the tables that its resource refers to, or that refer to it: a reference is written only to an
 * item that is there, and no item is removed that another one names.
 */
final class ItemReferences {
  private final Transactions connections;
  private final Dialect dialect;
  private final List<ItemReference> outgoing;
  private final List<ItemReference> incoming;
  private final boolean related;

  ItemReferences(Resource resource, Transactions connections, Dialect dialect) {
    this.connections = connections;
    this.dialect = dialect;
    this.outgoing = resource.related().stream().filter(reference -> reference.from().equals(resource.path())).toList();
    this.incoming = resource.related().stream().filter(reference -> reference.to().equals(resource.path())).toList();
    this.related = !resource.related().isEmpty() || !resource.askable().isEmpty() || !resource.numbers().isEmpty()
        || !resource.togethers().isEmpty() || resource.hasHistory() || !resource.filed().isEmpty();
  }

  /** Runs a write while no other write of related resources is under way. Without any it is a write like any other. */
  <T> T alone(Supplier<T> write) {
    return related ? connections.alone(dialect, write) : write.get();
  }

  boolean refers() {
    return !outgoing.isEmpty();
  }

  /**
   * Ends the write if a reference names an item that is not there.
   *
   * @param before the item as it is stored, or null for a new one. What it named before stays, since nobody could change
   *     an older item otherwise
   */
  void requireNamed(ObjectNode item, ObjectNode before) {
    List<Problem.Error> missing = new ArrayList<>();
    for (ItemReference reference : outgoing) {
      if (!item.hasNonNull(reference.property())) continue;
      String id = item.path(reference.property()).asText();
      if (before != null && before.hasNonNull(reference.property()) && before.path(reference.property()).asText().equals(id)) continue;
      ItemReference.Held named = reference.named();
      if (!exists("select 1 from " + quote(named.table()) + " where " + quote(named.column()) + " = ?", id)) {
        missing.add(new Problem.Error(reference.property(), "names no item of " + reference.to()));
      }
    }
    if (!missing.isEmpty()) throw Problem.unknownItems(missing);
  }

  /** Ends the write if another item still names this one. */
  void requireUnnamed(String id) {
    for (ItemReference reference : incoming) {
      ItemReference.Held holder = reference.holder();
      String sql = "select 1 from " + quote(holder.table()) + " where " + quote(holder.column()) + " = ?";
      boolean own = reference.from().equals(reference.to());
      boolean named = own ? exists(sql + " and " + quote(holder.idColumn()) + " <> ?", id, id) : exists(sql, id);
      if (named) throw Problem.conflict("An item of " + reference.from() + " still names this one");
    }
  }

  private boolean exists(String sql, String... values) {
    try (Connection connection = connections.getConnection();
        PreparedStatement statement = connection.prepareStatement(sql + " fetch first 1 rows only")) {
      for (int i = 0; i < values.length; i++) statement.setString(i + 1, values[i]);
      try (ResultSet found = statement.executeQuery()) {
        return found.next();
      }
    } catch (SQLException e) {
      throw new IllegalStateException("The related items could not be read: " + e.getMessage(), e);
    }
  }

  private static String quote(String name) {
    return SqlStoreDelegate.quote(name);
  }
}
