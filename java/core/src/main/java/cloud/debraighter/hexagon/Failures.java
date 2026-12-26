package cloud.debraighter.hexagon;

import java.util.Objects;

/**
 * Where the aspects tell the operator of a failure whose caller hears nothing of the details. It goes to the
 * standard error, unless whoever runs the application keeps a log of its own.
 */
public final class Failures {
  /** Hears of every failure. */
  public interface Listener {
    /** @param failure what was thrown, or null if the message says it all */
    void failed(String message, Throwable failure);
  }

  private static final Listener STANDARD_ERROR = (message, failure) -> {
    if (failure == null) System.err.println(message);
    else failure.printStackTrace();
  };

  private static volatile Listener listener = STANDARD_ERROR;

  private Failures() {}

  /** Lets this one hear of every failure in the process from now on. */
  public static void tell(Listener other) {
    listener = Objects.requireNonNull(other);
  }

  /** @param message names no token, no code and no person */
  public static void report(String message) {
    listener.failed(message, null);
  }

  public static void report(Throwable failure) {
    listener.failed(failure.getMessage() == null ? failure.toString() : failure.getMessage(), failure);
  }
}
