package cloud.debraighter.hexagon.rest;

/**
 * The utc-millisec format of networknt 1.5.9, whose pattern {@code ^[0-9]+(\\.?[0-9]+)?$} backtracks for a time that
 * grows with the square of its text, a minute for 100,000 digits. The scan here asks what the pattern asks.
 */
final class Milliseconds {
  static final String UTC_MILLISECOND = "^[0-9]+(\\.?[0-9]+)?$";

  private Milliseconds() {}

  /** Whether a text is digits, and digits after a point, if it has one. */
  static boolean isUtcMillisecond(String text) {
    int point = text.indexOf('.');
    int whole = point == -1 ? text.length() : point;
    if (whole == 0 || !JavaText.isDigits(text, 0, whole)) return false;
    return point == -1 || (point + 1 < text.length() && JavaText.isDigits(text, point + 1, text.length()));
  }
}
