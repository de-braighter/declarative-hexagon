package cloud.debraighter.hexagon.rules;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Canonical JSON of textual YAML scalars, expanded aliases, ordered arrays and sorted object keys. */
final class RuleFingerprint {
  private static final Comparator<String> KEY_ORDER =
      (first, second) -> Arrays.compare(first.codePoints().toArray(), second.codePoints().toArray());

  private RuleFingerprint() {}

  static String hash(Object value) {
    StringBuilder json = new StringBuilder();
    append(json, value);
    try {
      return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
          .digest(json.toString().getBytes(StandardCharsets.UTF_8)));
    } catch (NoSuchAlgorithmException error) {
      throw new IllegalStateException(error);
    }
  }

  private static void append(StringBuilder json, Object value) {
    if (value instanceof String scalar) {
      quote(json, scalar);
    } else if (value instanceof Map<?, ?> object) {
      Map<String, Object> sorted = new TreeMap<>(KEY_ORDER);
      object.forEach((key, entry) -> sorted.put((String) key, entry));
      json.append('{');
      boolean first = true;
      for (var entry : sorted.entrySet()) {
        if (!first) json.append(',');
        first = false;
        quote(json, entry.getKey());
        json.append(':');
        append(json, entry.getValue());
      }
      json.append('}');
    } else if (value instanceof List<?> array) {
      json.append('[');
      for (int index = 0; index < array.size(); index++) {
        if (index > 0) json.append(',');
        append(json, array.get(index));
      }
      json.append(']');
    } else {
      throw new IllegalArgumentException("Unsupported fingerprint value");
    }
  }

  private static void quote(StringBuilder json, String text) {
    json.append('"');
    for (int index = 0; index < text.length(); index++) {
      char character = text.charAt(index);
      switch (character) {
        case '"' -> json.append("\\\"");
        case '\\' -> json.append("\\\\");
        case '\b' -> json.append("\\b");
        case '\f' -> json.append("\\f");
        case '\n' -> json.append("\\n");
        case '\r' -> json.append("\\r");
        case '\t' -> json.append("\\t");
        default -> {
          if (character < 0x20 || character > 0x7e) {
            json.append("\\u");
            for (int shift = 12; shift >= 0; shift -= 4) {
              json.append(Character.forDigit(character >> shift & 0xf, 16));
            }
          } else {
            json.append(character);
          }
        }
      }
    }
    json.append('"');
  }
}
