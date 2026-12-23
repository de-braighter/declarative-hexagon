package cloud.debraighter.hexagon;

import java.util.List;

/** A failure the caller should hear about. The HTTP server turns it into problem+json. */
public class Problem extends RuntimeException {
  /** What is wrong with one property of the request, or with one query parameter. */
  public record Error(String property, String message) {}

  public final int status;
  /** Empty if the failure is not about single properties. */
  public final List<Error> errors;

  public Problem(int status, String message) {
    this(status, message, List.of());
  }

  public Problem(int status, String message, List<Error> errors) {
    super(message);
    this.status = status;
    this.errors = List.copyOf(errors);
  }

  public static Problem invalid(String message) {
    return new Problem(400, message);
  }

  /** A mistake in one property of the request, or in one query parameter. */
  public static Problem invalid(String property, String message) {
    return new Problem(400, "'" + property + "' " + message, List.of(new Error(property, message)));
  }

  public static Problem notFound(String id) {
    return new Problem(404, "No item with id " + id);
  }

  /** The request is fine, but not in the state the item is in. */
  public static Problem conflict(String message) {
    return new Problem(409, message);
  }

  /** The caller has decided on a version of the item that is no longer the latest. */
  public static Problem changed() {
    return new Problem(412, "The item has changed since it was read");
  }

  /** The request is well formed, but a business rule forbids it. */
  public static Problem ruleViolated(String message) {
    return new Problem(422, message);
  }
}
