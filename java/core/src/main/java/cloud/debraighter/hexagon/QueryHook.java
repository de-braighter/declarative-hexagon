package cloud.debraighter.hexagon;

import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * Handwritten code for a special query. It adds its own conditions and removes the parameters it has
 * dealt with. The default takes care of the rest.
 */
@FunctionalInterface
public interface QueryHook {
  void apply(ObjectNode parameters, Conditions conditions);

  /** Collects conditions in the language of the store, such as SQL. All of them have to be true. */
  interface Conditions {
    /** Values belong into the parameters, never into the text. */
    void add(String condition, Object... values);
  }
}
