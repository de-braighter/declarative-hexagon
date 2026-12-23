package cloud.debraighter.hexagon;

/** Who acts. Where the person comes from is the matter of the {@link SignIn}. */
public interface Person {
  /** For people to read, such as in a history. It does not have to be unique. */
  String name();

  /** Asked only for roles that the contract names. */
  boolean has(String role);
}
