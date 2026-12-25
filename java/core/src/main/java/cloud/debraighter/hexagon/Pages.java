package cloud.debraighter.hexagon;

import java.nio.file.Path;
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
   * One weave file of an application, and where the outside reaches its resources.
   *
   * @param weaveFile the file, or null if nobody knows it
   * @param name the name of the part, such as library, or lending.library for a part of a part, or "" for the outermost file
   * @param place what stands before the paths of its contract, such as /library, or "" if they stay as they are
   */
  record Placed(Path weaveFile, String name, String place, Declarations declarations) {}

  /**
   * The files by path. A path that ends in / is the start page below it. Mistakes go to problems, so
   * that they are reported at the start. The files are public: nothing of a resource that only the
   * application should know, such as a table, may get into them.
   *
   * @param application the weave files it is made of. The first one speaks for the whole application, and the
   *     others are its parts in the order in which the files name them. A file that only wraps one part is not among them
   */
  Map<String, File> files(List<Placed> application, List<String> problems);

  /** The same for an application of one weave file. */
  default Map<String, File> files(Declarations declarations, List<String> problems) {
    return files(List.of(new Placed(null, "", "", declarations)), problems);
  }
}
