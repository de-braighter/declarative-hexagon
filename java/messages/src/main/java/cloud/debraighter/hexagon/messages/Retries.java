package cloud.debraighter.hexagon.messages;

import java.time.Duration;
import java.util.List;

/** When a message comes again. */
final class Retries {
  /** The last pause stands for every later one. */
  private static final List<Duration> PAUSES = List.of(Duration.ofSeconds(1), Duration.ofSeconds(5),
      Duration.ofSeconds(15), Duration.ofSeconds(30), Duration.ofSeconds(60));

  /** After how many tries a receiver sets a message aside. */
  static final int MOST_ATTEMPTS = PAUSES.size() + 1;

  private Retries() {}

  /** @param attempt the try that failed, counted from 1 */
  static Duration pauseAfter(int attempt) {
    return PAUSES.get(Math.min(attempt, PAUSES.size()) - 1);
  }
}
