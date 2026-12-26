package cloud.debraighter.hexagon.messages;

import java.time.Duration;

/**
 * What came of a delivery.
 *
 * @param againAfter the pause after which the message has to come again, or null where it is done
 */
public record Outcome(Duration againAfter) {
  public static final Outcome DONE = new Outcome(null);

  public boolean isDone() {
    return againAfter == null;
  }
}
