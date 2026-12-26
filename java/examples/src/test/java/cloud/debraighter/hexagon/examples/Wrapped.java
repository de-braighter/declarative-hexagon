package cloud.debraighter.hexagon.examples;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** A weave file that holds nothing but one part, as a package of one application has it. */
final class Wrapped {
  /** The name of the part. */
  static final String PART = "inside";

  private Wrapped() {}

  /**
   * Writes the file into a new folder of its own.
   *
   * @param at the place of the part, such as /office, or "" for a part that keeps its paths
   */
  static Path file(Path weave, String at) throws IOException {
    Path folder = Files.createTempDirectory("wrapped");
    folder.toFile().deleteOnExit();
    Path file = Files.writeString(folder.resolve("weave.yaml"), "parts:\n  " + PART + ": { use: "
        + weave.toAbsolutePath().normalize() + (at.isEmpty() ? "" : ", at: " + at) + " }\n");
    file.toFile().deleteOnExit();
    return file;
  }

  /** The scenarios of an example in a new folder, for its application as a part at this place. */
  static Path scenarios(Path example, String at) throws IOException {
    Path folder = Files.createTempDirectory("wrapped");
    folder.toFile().deleteOnExit();
    Files.copy(example.resolve("persons.yaml"), folder.resolve("persons.yaml")).toFile().deleteOnExit();
    Path file = Files.writeString(folder.resolve("scenarios.yaml"),
        Files.readString(example.resolve("scenarios.yaml")).replace("at: /", "at: " + at + "/"));
    file.toFile().deleteOnExit();
    return file;
  }
}
