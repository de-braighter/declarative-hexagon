package cloud.debraighter.conventional.library;

/** A failure the caller should hear about. */
public class ApiException extends RuntimeException {
  public final int status;

  public ApiException(int status, String message) {
    super(message);
    this.status = status;
  }

  public static ApiException badRequest(String message) {
    return new ApiException(400, message);
  }

  public static ApiException notFound(String id) {
    return new ApiException(404, "No item with id " + id);
  }
}
