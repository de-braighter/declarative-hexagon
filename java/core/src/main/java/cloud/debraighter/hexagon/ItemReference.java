package cloud.debraighter.hexagon;

/**
 * A property that holds the id of an item of a resource, with the tables that keep both.
 *
 * @param from the path of the resource whose items have the property
 * @param to the path of the resource whose items it names
 */
public record ItemReference(String from, String property, String to, Held holder, Held named) {
  /** Where the items of a resource are kept, and the column that a reference is about: the one that names, or the id. */
  public record Held(String table, String idColumn, String column) {}
}
