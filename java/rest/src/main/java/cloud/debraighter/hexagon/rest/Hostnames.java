package cloud.debraighter.hexagon.rest;

/**
 * The hostname format of networknt 1.5.9, whose pattern repeats a group once per label. Java's engine recurses once per
 * repetition, so a text of about 1,600 signs overflowed the stack. The scan here asks what the pattern asks, without a
 * stack.
 */
final class Hostnames {
  static final String HOSTNAME =
      "^([a-zA-Z0-9]|[a-zA-Z0-9][a-zA-Z0-9\\-]{0,61}[a-zA-Z0-9])(\\.([a-zA-Z0-9]|[a-zA-Z0-9][a-zA-Z0-9\\-]{0,61}[a-zA-Z0-9]))*$";
  private static final int MOST_LABEL_LENGTH = 63;

  private Hostnames() {}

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
}
