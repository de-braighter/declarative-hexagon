package cloud.debraighter.hexagon;

import java.util.List;
import java.util.Set;

/**
 * Who may call an operation, as {@code security} in the contract says.
 *
 * @param open whether everybody may, also without a sign-in
 * @param alternatives sets of roles. A person needs all roles of at least one set, and an empty set fits every person
 */
public record Access(boolean open, List<Set<String>> alternatives) {
  public static final Access EVERYBODY = new Access(true, List.of());
  /** For what cannot be read. */
  static final Access NOBODY = new Access(false, List.of());

  /** @param person null if nobody is signed in */
  public boolean allows(Person person) {
    return open || person != null && alternatives.stream().anyMatch(roles -> roles.stream().allMatch(person::has));
  }
}
