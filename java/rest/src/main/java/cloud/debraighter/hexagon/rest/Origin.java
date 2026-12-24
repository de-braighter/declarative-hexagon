package cloud.debraighter.hexagon.rest;

import cloud.debraighter.hexagon.Problem;
import cloud.debraighter.hexagon.SignIn;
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

  /** @param signIn if there is one, a cookie may say who somebody is */
  static void check(RestEndpoint.Request request, SignIn signIn) {
    if (SAFE.contains(request.method())) return;
    String site = request.header("Sec-Fetch-Site");
    String origin = request.header("Origin");
    boolean own = site != null ? site.equals("same-origin") || site.equals("none")
        : origin == null ? signIn == null || request.header("Cookie") == null : same(origin, request.header("Host"), signIn == null ? null : signIn.address());
    if (!own) throw new Problem(403, "Only a page of this application may change something here");
  }

  /**
   * A door for programs looks at no cookie, so it does not matter whether there is one. A browser that says it
   * shows another site is refused all the same.
   */
  static void checkProgram(RestEndpoint.Request request, SignIn signIn) {
    String site = request.header("Sec-Fetch-Site");
    String origin = request.header("Origin");
    boolean own = (site == null || site.equals("same-origin") || site.equals("none"))
        && (origin == null || same(origin, request.header("Host"), signIn == null ? null : signIn.address()));
    if (!own) throw new Problem(403, "Only a program or a page of this application may come in here");
  }

  /** @param address the public one, if it is known. It also says whether the page came over https */
  private static boolean same(String origin, String host, URI address) {
    if (address != null) return origin.equalsIgnoreCase(address.getScheme() + "://" + address.getAuthority());
    try {
      String authority = URI.create(origin).getAuthority(); // null for the origin "null"
      return authority != null && authority.equalsIgnoreCase(host);
    } catch (IllegalArgumentException e) {
      return false;
    }
  }
}
