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

  /**
   * Finds out how the store will fit the contract. Nothing has changed before {@link #commit}, because an
   * application may have several stores, and what stands in the way of one keeps all of them as they are.
   *
   * @return what stands in the way
   */
  List<String> prepare(Path migrations, List<Resource> resources);

  /** Does what {@link #prepare} has found out, completely or not at all. */
  void commit();

  /** The application ends, or it does not start. What is not committed has never happened. */
  @Override
  default void close() {}
}
