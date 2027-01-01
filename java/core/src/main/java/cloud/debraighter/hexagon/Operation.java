package cloud.debraighter.hexagon;

import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The five CRUD operations, and the actions a contract adds to them. Each one knows the type that goes in and the type that comes out, and
 * how it appears in an OpenAPI contract.
 *
 * @param <I> the input
 * @param <O> the output
 */
public final class Operation<I, O> {
  public static final Operation<Query, Page> LIST =
      new Operation<>("List", Query.class, Page.class, "get", false, 200, false, Part::list);
  public static final Operation<ObjectNode, ObjectNode> CREATE =
      new Operation<>("Create", ObjectNode.class, ObjectNode.class, "post", false, 201, false, Part::create);
  public static final Operation<String, ObjectNode> READ =
      new Operation<>("Read", String.class, ObjectNode.class, "get", true, 200, false, Part::read);
  public static final Operation<ObjectNode, ObjectNode> UPDATE =
      new Operation<>("Update", ObjectNode.class, ObjectNode.class, "put", true, 200, false, Part::update);
  public static final Operation<String, ObjectNode> DELETE =
      new Operation<>("Delete", String.class, ObjectNode.class, "delete", true, 204, false, Part::delete);

  private static final List<Operation<?, ?>> ALL = List.of(LIST, CREATE, READ, UPDATE, DELETE);
  private static final Map<String, Operation<String, ObjectNode>> ACTIONS = new ConcurrentHashMap<>();

  /**
   * An action on an existing item, such as approve. The input is the id, the output is the item
   * after the action. In a contract it is POST /things/{id}/approve.
   */
  public static Operation<String, ObjectNode> action(String name) {
    String capitalized = capitalized(name);
    return ACTIONS.computeIfAbsent(capitalized, key ->
        new Operation<>(key, String.class, ObjectNode.class, "post", true, 200, true, Part::act));
  }

  /** The same action with several items in one call. In a contract it is POST /things/approve. */
  static Operation<ObjectNode, ObjectNode> together(String name) {
    return new Operation<>(capitalized(name), ObjectNode.class, ObjectNode.class, "post", false, 200, true, (part, call) -> {
      throw new IllegalStateException("A part gets a call for each item");
    });
  }

  /** The name with its first letter in capitals, such as Approve of approve. An empty name stays empty. */
  static String capitalized(String name) {
    return name.isEmpty() ? name : Character.toUpperCase(name.charAt(0)) + name.substring(1);
  }

  /** Whether the name, such as Create, is the name of an operation of CRUD. */
  static boolean isCrud(String name) {
    return ALL.stream().anyMatch(operation -> operation.name.equals(name));
  }

  /** The operation with this name as it appears in a hook point, for example Create or Approve. */
  static Operation<?, ?> named(String name) {
    for (Operation<?, ?> operation : ALL) {
      if (operation.name.equals(name)) return operation;
    }
    return action(name);
  }

  /** The method of a part that does the work of this operation. */
  @FunctionalInterface
  interface Work<I, O> {
    void apply(Part part, Call<I, O> call);
  }

  public final String name;
  final Class<I> input;
  final Class<O> output;
  public final String method;
  public final boolean onItem;
  public final int status;
  public final boolean action;
  final Work<I, O> work;

  private Operation(
      String name, Class<I> input, Class<O> output, String method, boolean onItem, int status,
      boolean action, Work<I, O> work) {
    this.name = name;
    this.input = input;
    this.output = output;
    this.method = method;
    this.onItem = onItem;
    this.status = status;
    this.action = action;
    this.work = work;
  }

  static List<Operation<?, ?>> values() {
    return ALL;
  }

  int ordinal() {
    return action ? ALL.size() : ALL.indexOf(this);
  }

  /** The name as it appears in a path and in the weave file, for example approve. */
  public String segment() {
    return Character.toLowerCase(name.charAt(0)) + name.substring(1);
  }

  @Override
  public String toString() {
    return name;
  }
}
