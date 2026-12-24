package cloud.debraighter.hexagon.mcp;

import java.util.HashMap;
import java.util.Map;
import java.util.function.LongSupplier;

/** How many calls one person can make in a minute. An agent that goes round in circles should not wear out the application. */
final class Limit {
  private static final long MINUTE = 60_000_000_000L;

  private record Window(long start, int calls) {}

  private final int most;
  private final LongSupplier clock;
  private final Map<String, Window> windows = new HashMap<>();

  /** @param clock in nanoseconds, from any beginning */
  Limit(int most, LongSupplier clock) {
    this.most = most;
    this.clock = clock;
  }

  /** @return 0 if the call may happen, otherwise after how many seconds the next one may */
  synchronized long wait(String person) {
    long now = clock.getAsLong();
    windows.values().removeIf(window -> now - window.start() >= MINUTE);
    Window window = windows.getOrDefault(person, new Window(now, 0));
    if (window.calls() >= most) return (MINUTE - (now - window.start())) / 1_000_000_000L + 1;
    windows.put(person, new Window(window.start(), window.calls() + 1));
    return 0;
  }
}
