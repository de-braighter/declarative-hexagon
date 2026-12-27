package cloud.debraighter.hexagon;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;

/** Reads the YAML files of an application, wherever they lie. */
public final class YamlFiles {
  private YamlFiles() {}

  /** The tree of a file. */
  public static JsonNode tree(ObjectMapper yaml, Path file) throws IOException {
    return isOnDisk(file) ? yaml.readTree(file.toFile()) : yaml.readTree(Files.readAllBytes(file));
  }

  /** The tokens of a file, for the caller to close. */
  static JsonParser parser(ObjectMapper yaml, Path file) throws IOException {
    return isOnDisk(file) ? yaml.createParser(file.toFile()) : yaml.createParser(Files.readAllBytes(file));
  }

  /** Jackson names a file of the disk in its problems, which it cannot do for bytes. */
  private static boolean isOnDisk(Path file) {
    return file.getFileSystem() == FileSystems.getDefault();
  }
}
