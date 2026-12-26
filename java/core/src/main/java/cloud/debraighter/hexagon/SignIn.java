package cloud.debraighter.hexagon;

import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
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
  /** Where a page sends a POST to sign out. The header Location of the answer says where to go then. */
  String OUT = "/sign-out";

  /**
   * What a sign-in gets to see of a request. The body stays out.
   *
   * @param method in capital letters
   * @param path the decoded path
   * @param query the query string as it was sent, or null
   * @param headers the first value of a header by its name in small letters
   */
  record Request(String method, String path, String query, Map<String, String> headers) {
    /** The cookie with this name as it was sent, or null. */
    public String cookie(String name) {
      for (String pair : headers.getOrDefault("cookie", "").split(";")) {
        String[] parts = pair.strip().split("=", 2);
        if (parts[0].equals(name) && parts.length == 2) return parts[1];
      }
      return null;
    }

    /** Whether a program brings a token in the header Authorization. It counts before any cookie. */
    public boolean bringsToken() {
      return headers.getOrDefault("authorization", "").regionMatches(true, 0, "Bearer ", 0, 7);
    }

    /** The parameter with this name out of the query, or null. */
    public String parameter(String name) {
      if (query == null) return null;
      for (String pair : query.split("&")) {
        String[] parts = pair.split("=", 2);
        if (parts[0].equals(name) && parts.length == 2) return decode(parts[1]);
      }
      return null;
    }

    /** Printable ASCII, no second slash and no backslash, because browsers take that for a host. */
    private static final String PATH = "/([!-.0-\\[\\]-~][!-\\[\\]-~]{0,1000})?";

    /** The way back after the sign-in. Only a path of this application, so that a link cannot lead elsewhere. */
    public String back() {
      String back = parameter("back");
      return back != null && back.matches(PATH) ? back : "/ui/";
    }

    /** Text out of a URL. */
    public static String decode(String text) {
      try {
        return URLDecoder.decode(text, StandardCharsets.UTF_8);
      } catch (IllegalArgumentException e) {
        throw Problem.invalid("The request is not encoded as a URL");
      }
    }
  }

  /** @param html a page, or null if there is none */
  record Answer(int status, Map<String, String> headers, String html) {}

  /**
   * The person who sends the request, or null. A role is never taken from the request itself. A program that brings a
   * token acts for the person of the token, or as itself; a wrong token is a {@link Problem} with status 401.
   */
  Person person(Request request);

  /**
   * The person in whose name a program sends the request, or null. Only the header Authorization says so, and
   * never a cookie. What stands there and is wrong is a {@link Problem} with status 401. So is nothing at all, if
   * there is an {@link #issuer}.
   */
  default Person agent(Request request) {
    return null;
  }

  /** The provider that gives a program the token of a person, as it calls itself, or null if there is none. */
  default String issuer() {
    return null;
  }

  /**
   * The address at which people reach the application, without a path, or null if only this machine does. A
   * server answers to no other name then, and a change has to come from a page of this address.
   */
  default URI address() {
    return null;
  }

  /** The paths that belong to the sign-in. No resource and no page may use them. */
  default Set<String> paths() {
    return Set.of();
  }

  /** Answers a request to one of the paths. */
  default Answer answer(Request request) {
    throw new UnsupportedOperationException("There is nothing at " + request.path());
  }
}
