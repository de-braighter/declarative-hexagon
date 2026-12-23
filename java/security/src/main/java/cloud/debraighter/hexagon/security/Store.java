package cloud.debraighter.hexagon.security;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Keeps something for a while under a secret that nobody can guess. It lives in the memory of this
 * process, so a restart ends everything in it.
 */
final class Store<T> {
  private record Kept<T>(T value, Instant end, Instant used) {}

  private static final SecureRandom RANDOM = new SecureRandom();
  private static final int SECRET_BYTES = 32;

  private final Map<String, Kept<T>> kept = new LinkedHashMap<>();
  private final Clock clock;
  private final Duration life;
  private final Duration idle;
  private final int limit;

  /**
   * @param life after which it is gone in any case
   * @param idle after which it is gone if nobody has asked for it
   * @param limit how many there may be. The oldest one goes first
   */
  Store(Clock clock, Duration life, Duration idle, int limit) {
    this.clock = clock;
    this.life = life;
    this.idle = idle;
    this.limit = limit;
  }

  /** Returns the secret. */
  synchronized String keep(T value) {
    byte[] bytes = new byte[SECRET_BYTES];
    RANDOM.nextBytes(bytes);
    String secret = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    keep(secret, value);
    return secret;
  }

  /** Under a name from elsewhere. False if there is something already. */
  synchronized boolean keep(String name, T value) {
    kept.values().removeIf(this::over);
    if (kept.containsKey(name)) return false;
    if (kept.size() >= limit) kept.remove(kept.keySet().iterator().next());
    kept.put(name, new Kept<>(value, clock.instant().plus(life), clock.instant()));
    return true;
  }

  synchronized T find(String secret) {
    Kept<T> found = secret == null ? null : kept.get(secret);
    if (found == null) return null;
    if (over(found)) {
      kept.remove(secret);
      return null;
    }
    kept.put(secret, new Kept<>(found.value(), found.end(), clock.instant()));
    return found.value();
  }

  /** Finds it for the last time. */
  synchronized T take(String secret) {
    T found = find(secret);
    kept.remove(secret);
    return found;
  }

  private boolean over(Kept<T> one) {
    Instant now = clock.instant();
    return !now.isBefore(one.end()) || !now.isBefore(one.used().plus(idle));
  }
}
