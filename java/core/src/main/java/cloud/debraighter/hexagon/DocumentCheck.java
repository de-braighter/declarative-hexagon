package cloud.debraighter.hexagon;

import java.util.List;

/** Reads the documents that the weave file names and checks them against the contract, before any part is built. */
@FunctionalInterface
public interface DocumentCheck {
  /**
   * Called for every application, also for one that names no documents or already has problems, so that the check
   * holds the documents of the application it saw last and of no other. Mistakes go to problems, so that they are
   * reported at the start.
   */
  void check(Declarations declarations, List<String> problems);

  /**
   * The forms beside JSON in which the application that was checked last offers one item of a resource, in the order
   * of its contract. They stay those of that application, whatever is checked later.
   */
  default List<DocumentForm> forms(String path) {
    return List.of();
  }
}
