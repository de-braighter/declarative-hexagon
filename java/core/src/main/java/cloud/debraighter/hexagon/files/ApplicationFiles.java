package cloud.debraighter.hexagon.files;

import java.nio.file.Path;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;

/**
 * The driven port behind which the files of an application lie where no folder of the disk holds them: its weave file,
 * its contracts, and what they name beside them. They may lie in memory, in an archive, or in a row of a database.
 * They are read while an application is put together, and never for a request.
 *
 * <p>Everything that reads an application takes a {@link Path}. A file of the disk is one already, and {@link #path}
 * gives one for the files of this port, so {@code Weaver.application(files.path("weave.yaml"), registry)} starts it.
 */
public interface ApplicationFiles {
  /** The path of every file from the folder that they share, with a slash between its names, such as library/openapi.yaml. */
  Set<String> names();

  /** The bytes of the file of this name, or nothing if there is none. */
  Optional<byte[]> content(String name);

  /** A path to one of these files or folders, which only reads. Every path that is resolved from it stays among them. */
  default Path path(String name) {
    return new HeldFiles(this).getPath("/", name);
  }

  /** The files that a program holds itself, by their names. */
  static ApplicationFiles inMemory(Map<String, byte[]> contentsByName) {
    Map<String, byte[]> contents = new TreeMap<>(contentsByName);
    return new ApplicationFiles() {
      @Override
      public Set<String> names() {
        return contents.keySet();
      }

      @Override
      public Optional<byte[]> content(String name) {
        return Optional.ofNullable(contents.get(name));
      }
    };
  }
}
