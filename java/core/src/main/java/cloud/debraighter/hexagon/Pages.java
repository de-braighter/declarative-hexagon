package cloud.debraighter.hexagon;

import java.util.List;
import java.util.Map;

/** Adds files that are served beside the resources, such as a user interface. */
@FunctionalInterface
public interface Pages {
  /** One file as it is sent. */
  record File(String contentType, byte[] content) {}

  /**
   * Stands for an answer that is made for each request: who asks, and what this person may do. The driving
   * adapter fills it in, because only it knows the request. The answer names no role.
   */
  File PERSON = new File("application/json", new byte[0]);

  /**
   * The files by path. A path that ends in / is the start page below it. Mistakes go to problems, so
   * that they are reported at the start. The files are public: nothing of a resource that only the
   * application should know, such as a table, may get into them.
   */
  Map<String, File> files(Declarations declarations, List<String> problems);
}
