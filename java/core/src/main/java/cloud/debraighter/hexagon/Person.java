package cloud.debraighter.hexagon;

/** Who acts. Where the person comes from is the matter of the {@link SignIn}. */
public interface Person {
  /** For people to read, such as in a history. It does not have to be unique. */
  String name();

  /** Tells this person from everybody else. Where names are not unique, the sign-in has to know better. */
  default String id() {
    return name();
  }

  /** Asked only for roles that the contract or the weave file names. */
  boolean has(String role);
}
