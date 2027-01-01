package cloud.debraighter.hexagon;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.function.Supplier;
import java.util.regex.Pattern;

/** The day that it is now where the application works. */
public final class Today {
  /** The variable that names the time zone in which a day begins. */
  public static final String TIME_ZONE = "TIME_ZONE";
  /** The names that both builds know: UTC, or a region with a place. */
  private static final Pattern NAME = Pattern.compile("UTC|[A-Z][A-Za-z_]+(/[A-Z][A-Za-z0-9_+-]*)+");

  /** The day of UTC. */
  public static final Supplier<LocalDate> UTC = () -> LocalDate.now(ZoneOffset.UTC);

  private Today() {}

  /** The day in the time zone of the environment, which is UTC where it names none. */
  public static Supplier<LocalDate> of(Map<String, String> environment) {
    return of(environment, Clock.systemUTC());
  }

  /** @param clock tells the time, for a test */
  public static Supplier<LocalDate> of(Map<String, String> environment, Clock clock) {
    String name = environment.getOrDefault(TIME_ZONE, "UTC");
    if (!NAME.matcher(name).matches() || !ZoneId.getAvailableZoneIds().contains(name)) {
      throw new IllegalArgumentException(TIME_ZONE + " must be the name of a time zone, such as Europe/Zurich, or UTC");
    }
    Clock there = clock.withZone(ZoneId.of(name));
    return () -> LocalDate.now(there);
  }
}
