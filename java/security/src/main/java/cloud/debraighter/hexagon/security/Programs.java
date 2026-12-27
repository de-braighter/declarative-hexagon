package cloud.debraighter.hexagon.security;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * The programs that may act in their own name, without a person, each with its roles. They come from the
 * environment, so whoever runs the application admits them, and nobody at the provider can.
 */
final class Programs {
  static final String VARIABLE = "SIGN_IN_PROGRAMS";

  private Programs() {}

  /** Reads {@code approval-robot=LEAD;importer=STAFF,LEAD}. Nothing written admits no program. */
  static Map<String, Set<String>> of(String text) {
    if (trimmed(text).isEmpty()) return Map.of();
    Map<String, Set<String>> rolesByProgram = new LinkedHashMap<>();
    for (String entry : text.split(";", -1)) {
      String[] parts = entry.split("=", -1);
      if (parts.length != 2 || trimmed(parts[0]).isEmpty()) throw unreadable();
      if (rolesByProgram.putIfAbsent(trimmed(parts[0]), roles(parts[1])) != null) throw unreadable();
    }
    return Collections.unmodifiableMap(rolesByProgram);
  }

  private static Set<String> roles(String text) {
    Set<String> roles = new LinkedHashSet<>();
    for (String role : text.split(",", -1)) {
      if (trimmed(role).isEmpty()) throw unreadable();
      roles.add(trimmed(role));
    }
    return Collections.unmodifiableSet(roles);
  }

  /** Without the spaces and ends of lines around it, which every language of this project takes alike. */
  private static String trimmed(String text) {
    return text.replaceAll("^[ \\t\\r\\n]+|[ \\t\\r\\n]+\\z", "");
  }

  private static IllegalArgumentException unreadable() {
    return new IllegalArgumentException(VARIABLE + " must name each program once, with its roles, such as approval-robot=LEAD;importer=STAFF,LEAD");
  }
}
