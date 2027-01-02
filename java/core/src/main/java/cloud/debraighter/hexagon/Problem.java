package cloud.debraighter.hexagon;

import java.util.List;

/** A failure the caller should hear about. The HTTP server turns it into problem+json. */
public class Problem extends RuntimeException {
  /**
   * What is wrong with one property of the request, or with one query parameter.
   *
   * @param at the place in the body as a JSON pointer, which may lie inside the property, or null
   */
  public record Error(String property, String message, String at) {
    public Error(String property, String message) {
      this(property, message, null);
    }
  }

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

  /** A mistake inside a property of the request. */
  public static Problem invalid(String property, String at, String message) {
    return new Problem(400, "'" + at + "' " + message, List.of(new Error(property, message, at)));
  }

  public static Problem notFound(String id) {
    return new Problem(404, "No item with id " + id);
  }

  /** @param missing the properties that refer to an item which does not exist */
  public static Problem unknownItems(List<Error> missing) {
    return new Problem(422, missing.stream().map(error -> "'" + error.property() + "' " + error.message())
        .collect(java.util.stream.Collectors.joining(", ")), missing);
  }

  /** Whoever may only write the own items has named somebody else as the owner. */
  static Problem notYours(String property) {
    String message = "names somebody else, but you may only write your own items";
    return new Problem(422, "'" + property + "' " + message, List.of(new Error(property, message)));
  }

  /** The item gets a number that shows a year, and has no date to take it from. */
  static Problem missingDate(String date, String number) {
    String message = "has to hold a date, whose year '" + number + "' shows";
    return new Problem(422, "'" + date + "' " + message, List.of(new Error(date, message)));
  }

  /** A file whose content is not written as the contract says. */
  static Problem notBase64(String property) {
    String message = "is not base64";
    return new Problem(422, "'" + property + "' " + message, List.of(new Error(property, message)));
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
