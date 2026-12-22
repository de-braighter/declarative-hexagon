package cloud.debraighter.hexagon;

/** A failure the caller should hear about. The HTTP server turns it into problem+json. */
public class Problem extends RuntimeException {
  public final int status;

  public Problem(int status, String message) {
    super(message);
    this.status = status;
  }

  public static Problem invalid(String message) {
    return new Problem(400, message);
  }

  public static Problem notFound(String id) {
    return new Problem(404, "No item with id " + id);
  }

  /** The request is fine, but not in the state the item is in. */
  public static Problem conflict(String message) {
    return new Problem(409, message);
  }

  /** The request is well formed, but a business rule forbids it. */
  public static Problem ruleViolated(String message) {
    return new Problem(422, message);
  }
}
