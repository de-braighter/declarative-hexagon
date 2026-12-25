package cloud.debraighter.hexagon.ui;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;

/**
 * A file that ui.yaml names beside itself: a text, a style, a logo or a part. It lies below the folder of ui.yaml,
 * never above it and never behind a link, and it is no larger than its kind allows.
 */
final class BesideFile {
  /** The name of a file, as the schema of ui.yaml allows it: folders and a name of plain signs, and an ending. */
  static final Pattern NAME = Pattern.compile("[A-Za-z0-9_-]+(/[A-Za-z0-9_-]+)*\\.[a-z]+");

  private BesideFile() {}

  /** The bytes of the file, or null with the problem added. */
  static byte[] read(Path ui, String where, String name, int maxBytes, List<String> problems) {
    String said = where + ": " + name;
    Path file = ui.toAbsolutePath().getParent();
    for (String segment : name.split("/")) {
      file = file.resolve(segment);
      if (Files.isSymbolicLink(file)) return refused(problems, said + " is a link, and ui.yaml names files only");
    }
    if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) return refused(problems, said + " is no file");
    try {
      if (Files.size(file) > maxBytes) return refused(problems, said + " is larger than " + maxBytes + " bytes");
      return Files.readAllBytes(file);
    } catch (IOException e) {
      return refused(problems, said + " cannot be read");
    }
  }

  private static byte[] refused(List<String> problems, String problem) {
    problems.add(problem);
    return null;
  }
}
