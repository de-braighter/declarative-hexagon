package cloud.debraighter.hexagon.start;

import java.util.List;

/** A package that no environment can run, with every reason. Another try does not help. */
final class WrongPackage extends Exception {
  private static final long serialVersionUID = 1;

  WrongPackage(String message) {
    super(message);
  }

  WrongPackage(Object file, List<String> problems) {
    this(file + ":\n- " + String.join("\n- ", problems));
  }
}
