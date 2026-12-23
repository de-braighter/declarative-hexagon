package cloud.debraighter.hexagon.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** How long something is remembered, and what the environment has to say. */
class SessionTest {
  private Instant now = Instant.parse("2026-12-23T08:00:00Z");

  private final Clock clock = new Clock() {
    @Override
    public Instant instant() {
      return now;
    }

    @Override
    public ZoneId getZone() {
      return ZoneOffset.UTC;
    }

    @Override
    public Clock withZone(ZoneId zone) {
      return this;
    }
  };

  private final Store<String> store = new Store<>(clock, Duration.ofHours(10), Duration.ofHours(1), 3);

  @Test
  void aSessionEndsAfterABreakAndAfterADay() {
    String unused = store.keep("Lea");
    String used = store.keep("Sam");
    for (int half = 1; half < 20; half++) {
      now = now.plus(Duration.ofMinutes(30));
      assertEquals("Sam", store.find(used), "after " + half);
    }
    assertNull(store.find(unused));
    now = now.plus(Duration.ofMinutes(30));
    assertNull(store.find(used));
  }

  @Test
  void whatIsTakenIsGone() {
    String secret = store.keep("Lea");
    assertEquals(43, secret.length()); // 256 bits
    assertNotEquals(secret, store.keep("Lea"));
    assertEquals("Lea", store.take(secret));
    assertNull(store.take(secret));
    assertNull(store.find(null));
  }

  @Test
  void aNameIsKeptOnce() {
    assertTrue(store.keep("state", "used"));
    assertFalse(store.keep("state", "used"));
    now = now.plus(Duration.ofHours(1));
    assertTrue(store.keep("state", "used"));
  }

  @Test
  void thereIsALimit() {
    String first = store.keep("1");
    String second = store.keep("2");
    store.keep("3");
    store.keep("4");
    assertNull(store.find(first));
    assertEquals("2", store.find(second));
  }

  @Test
  void whatIsSealedComesBackForAWhileAndUnchanged() {
    Sealed sealed = new Sealed(clock, Duration.ofMinutes(10));
    String closed = sealed.seal("state\nZoë");
    assertNotEquals(closed, sealed.seal("state\nZoë"));
    assertEquals("state\nZoë", sealed.open(closed));
    // Bytes, not letters: the last letter has bits that mean nothing.
    byte[] bytes = Base64.getUrlDecoder().decode(closed);
    for (int i = 0; i < bytes.length; i++) {
      bytes[i] ^= 1;
      assertNull(sealed.open(Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)), "changed at " + i);
      bytes[i] ^= 1;
    }
    for (String other : new String[] {null, "", "AAAA", "%", "A".repeat(80)}) assertNull(sealed.open(other));
    assertNull(new Sealed(clock, Duration.ofMinutes(10)).open(closed));
    now = now.plus(Duration.ofMinutes(10));
    assertNull(sealed.open(closed));
  }

  private static Map<String, String> environment() {
    return new HashMap<>(Map.of("SIGN_IN_ISSUER", "https://id.example/realms/one", "SIGN_IN_CLIENT", "expenses",
        "SIGN_IN_SECRET", "very-secret", "SIGN_IN_ROLES", "roles", "SIGN_IN_ADDRESS", "https://expenses.example"));
  }

  @Test
  void theSecretStaysOutOfEveryText() {
    assertFalse(Provider.of(environment()).toString().contains("very-secret"));
    assertNull(Provider.of(Map.of("PATH", "/bin")));
  }

  @ParameterizedTest
  @ValueSource(strings = {"SIGN_IN_ISSUER", "SIGN_IN_CLIENT", "SIGN_IN_SECRET", "SIGN_IN_ROLES", "SIGN_IN_ADDRESS"})
  void anIncompleteProviderIsAMistake(String missing) {
    Map<String, String> environment = environment();
    environment.remove(missing);
    var error = assertThrows(IllegalArgumentException.class, () -> Provider.of(environment));
    assertTrue(error.getMessage().endsWith(missing), error::getMessage);
  }

  @ParameterizedTest
  @CsvSource({"SIGN_IN_ISSUER, http://id.example", "SIGN_IN_ADDRESS, http://expenses.example",
      "SIGN_IN_ADDRESS, http://localhost.evil.example", "SIGN_IN_ADDRESS, https://expenses.example/ui",
      "SIGN_IN_ADDRESS, https://expenses.example/", "SIGN_IN_ADDRESS, expenses.example"})
  void anAddressHasToBeSafe(String name, String address) {
    Map<String, String> environment = environment();
    environment.put(name, address);
    var error = assertThrows(IllegalArgumentException.class, () -> Provider.of(environment));
    assertTrue(error.getMessage().contains(name), error::getMessage);
  }
}
