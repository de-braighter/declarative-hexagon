package cloud.debraighter.hexagon.rest;

/**
 * The JSON pointer formats of networknt 1.5.9, whose patterns repeat a group once per sign. Java's engine recurses once
 * per repetition, so a text of about 1,600 signs overflowed the stack. Each scan here asks what its pattern asks,
 * without a stack.
 */
final class JsonPointers {
  static final String JSON_POINTER = "^(/([^/#~]|[~](?=[01]))*)*$";
  static final String RELATIVE_JSON_POINTER = "^(0|([1-9]\\d*))(#|(/([^/#~]|[~](?=[01]))*)*)$";

  private JsonPointers() {}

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
