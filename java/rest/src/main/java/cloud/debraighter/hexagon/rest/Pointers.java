package cloud.debraighter.hexagon.rest;

/**
 * Formats of networknt 1.5.9 whose patterns repeat a group once per sign or label. Java's engine recurses once per
 * repetition, so a text of about 1,600 signs overflowed the stack, and utc-millisec took a minute for 100,000 digits.
 * Each scan here asks what its pattern asks, without a stack.
 */
final class Pointers {
  static final String HOSTNAME =
      "^([a-zA-Z0-9]|[a-zA-Z0-9][a-zA-Z0-9\\-]{0,61}[a-zA-Z0-9])(\\.([a-zA-Z0-9]|[a-zA-Z0-9][a-zA-Z0-9\\-]{0,61}[a-zA-Z0-9]))*$";
  static final String JSON_POINTER = "^(/([^/#~]|[~](?=[01]))*)*$";
  static final String RELATIVE_JSON_POINTER = "^(0|([1-9]\\d*))(#|(/([^/#~]|[~](?=[01]))*)*)$";
  private static final int MOST_LABEL_LENGTH = 63;

  private Pointers() {}

  /** Whether a text is digits, and digits after a point, if it has one. */
  static boolean isUtcMillisecond(String text) {
    int point = text.indexOf('.');
    int whole = point == -1 ? text.length() : point;
    if (whole == 0 || !JavaText.isDigits(text, 0, whole)) return false;
    return point == -1 || (point + 1 < text.length() && JavaText.isDigits(text, point + 1, text.length()));
  }

  /** Whether a text is labels between points, each of 1 to 63 letters, digits and hyphens, with no hyphen at an end. */
  static boolean isHostname(String text) {
    int start = 0;
    while (true) {
      int point = text.indexOf('.', start);
      int end = point == -1 ? text.length() : point;
      if (!isLabel(text, start, end)) return false;
      if (point == -1) return true;
      start = point + 1;
    }
  }

  private static boolean isLabel(String text, int start, int end) {
    if (end - start < 1 || end - start > MOST_LABEL_LENGTH) return false;
    if (text.charAt(start) == '-' || text.charAt(end - 1) == '-') return false;
    for (int place = start; place < end; place++) if (!isOfLabel(text.charAt(place))) return false;
    return true;
  }

  private static boolean isOfLabel(char sign) {
    return sign == '-' || (JavaText.isWord(sign) && sign != '_');
  }

  /** Whether a text is empty, or starts with {@code /}, holds no {@code #}, and each {@code ~} in it stands before 0 or 1. */
  static boolean isJsonPointer(String text) {
    return text.isEmpty() || (text.charAt(0) == '/' && text.indexOf('#') == -1 && hasEscapesOnly(text));
  }

  private static boolean hasEscapesOnly(String text) {
    for (int tilde = text.indexOf('~'); tilde != -1; tilde = text.indexOf('~', tilde + 1)) {
      if (tilde + 1 == text.length() || (text.charAt(tilde + 1) != '0' && text.charAt(tilde + 1) != '1')) return false;
    }
    return true;
  }

  /** Whether a text is 0 or a number without a leading zero, then {@code #} or a JSON pointer. */
  static boolean isRelativeJsonPointer(String text) {
    if (text.isEmpty() || !JavaText.isDigit(text.charAt(0))) return false;
    int end = 1;
    if (text.charAt(0) != '0') while (end < text.length() && JavaText.isDigit(text.charAt(end))) end++;
    String rest = text.substring(end);
    return rest.equals("#") || isJsonPointer(rest);
  }
}
