package cloud.debraighter.hexagon.rest;

import cloud.debraighter.hexagon.Problem;
import java.net.URI;
import java.util.Set;

/**
 * Keeps other web sites from using the browser of a person to change something here. A browser says
 * where a request comes from. A program that is not a browser says nothing, and is let through as long
 * as it brings no cookie: a cookie may be somebody's sign-in.
 */
final class Origin {
  private static final Set<String> SAFE = Set.of("GET", "HEAD", "OPTIONS");

  private Origin() {}

  /** @param signIn whether a cookie may say who somebody is */
  static void check(RestEndpoint.Request request, boolean signIn) {
    if (SAFE.contains(request.method())) return;
    String site = request.header("Sec-Fetch-Site");
    String origin = request.header("Origin");
    boolean own = site != null ? site.equals("same-origin") || site.equals("none")
        : origin == null ? !signIn || request.header("Cookie") == null : same(origin, request.header("Host"));
    if (!own) throw new Problem(403, "Only a page of this application may change something here");
  }

  private static boolean same(String origin, String host) {
    try {
      String authority = URI.create(origin).getAuthority(); // null for the origin "null"
      return authority != null && authority.equalsIgnoreCase(host);
    } catch (IllegalArgumentException e) {
      return false;
    }
  }
}
