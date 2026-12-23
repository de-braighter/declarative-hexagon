package cloud.debraighter.hexagon;

import java.util.Map;
import java.util.Set;

/**
 * Knows who sends a request. The contract says which role an operation needs; who has it, and how a
 * person proves to be that person, is decided here.
 */
@FunctionalInterface
public interface SignIn {
  /** Where a page sends somebody to sign in, if the sign-in has a path for it. The query {@code back} is the way back. */
  String IN = "/sign-in";
  /** Where a page sends a POST to sign out. */
  String OUT = "/sign-out";

  /**
   * What a sign-in gets to see of a request. The body stays out.
   *
   * @param method in capital letters
   * @param path the decoded path
   * @param query the query string as it was sent, or null
   * @param headers the first value of a header by its name in small letters
   */
  record Request(String method, String path, String query, Map<String, String> headers) {}

  /** @param html a page, or null if there is none */
  record Answer(int status, Map<String, String> headers, String html) {}

  /** The person who sends the request, or null. A role is never taken from the request itself. */
  Person person(Request request);

  /** The paths that belong to the sign-in. No resource and no page may use them. */
  default Set<String> paths() {
    return Set.of();
  }

  /** Answers a request to one of the paths. */
  default Answer answer(Request request) {
    throw new UnsupportedOperationException("There is nothing at " + request.path());
  }
}
