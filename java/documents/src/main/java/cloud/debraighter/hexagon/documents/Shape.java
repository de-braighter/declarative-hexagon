package cloud.debraighter.hexagon.documents;

import java.util.Map;

/** What the data of a document holds, as far as a contract says it: the members of an object and the rows of a list. */
interface Shape {
  /** The shape of a member, or null where the contract names none. */
  Shape member(String name);

  /** The shape that a row of this list is read in, or null where this is no list. */
  Shape rows();

  /** Whether the data may hold no value there. A contract's shape says so of none; the trial with the least item finds it. */
  default boolean optional() {
    return false;
  }

  /** A value that the contract leaves open: every path into it may hold something. */
  Shape OPEN = new Shape() {
    @Override
    public Shape member(String name) {
      return this;
    }

    @Override
    public Shape rows() {
      return this;
    }
  };

  /** A text, a number or a truth value: nothing lies below it. */
  Shape VALUE = of(Map.of());

  /** An object of these members. */
  static Shape of(Map<String, Shape> members) {
    return new Shape() {
      @Override
      public Shape member(String name) {
        return members.get(name);
      }

      @Override
      public Shape rows() {
        return null;
      }
    };
  }

  /** A list whose rows have this shape. A row that is no object stands under the name "value", as the build reads it. */
  static Shape listOf(Shape row, boolean object) {
    Shape read = object ? row : of(Map.of("value", row));
    return new Shape() {
      @Override
      public Shape member(String name) {
        return null;
      }

      @Override
      public Shape rows() {
        return read;
      }
    };
  }
}
