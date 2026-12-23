package cloud.debraighter.hexagon;

import java.util.List;
import java.util.Map;

/** Adds files that are served beside the resources, such as a user interface. */
@FunctionalInterface
public interface Pages {
  /** One file as it is sent. */
  record File(String contentType, byte[] content) {}

  /**
   * The files by path. A path that ends in / is the start page below it. Mistakes go to problems, so
   * that they are reported at the start. The files are public: nothing of a resource that only the
   * application should know, such as a table, may get into them.
   */
  Map<String, File> files(Map<String, Resource> resources, List<String> problems);
}
