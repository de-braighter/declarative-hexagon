package cloud.debraighter.hexagon;

import java.nio.file.Path;
import java.util.List;

/** What a driven part does once for all its resources, before any part of the application is built. */
public interface Storage extends AutoCloseable {
  /**
   * Finds mistakes without touching the store.
   *
   * @param migrations the file that says what has happened to the data, or null
   */
  List<String> check(Path migrations, List<Resource> resources);

  /** Makes the store fit the contract. Returns what stands in the way, and then nothing has changed. */
  List<String> prepare(Path migrations, List<Resource> resources);

  /** The application ends. */
  @Override
  default void close() {}
}
