package cloud.debraighter.hexagon.rest;

/** The classes of signs of Java's regular expressions without flags, which the scanned formats read as its patterns do. */
final class JavaText {
  private JavaText() {}

  /** Whether a sign is in `\s`: a space, a tab, a line feed, a vertical tab, a form feed or a carriage return. */
  static boolean isBlank(char sign) {
    return sign == ' ' || sign == '\t' || sign == '\n' || sign == '\u000B' || sign == '\f' || sign == '\r';
  }

  /** Whether a sign ends a line for `.`, which matches every other. */
  static boolean isLineEnd(char sign) {
    return sign == '\n' || sign == '\r' || sign == '\u0085' || sign == '\u2028' || sign == '\u2029';
  }

  /** Whether a sign is in `\d`, an ASCII digit. */
  static boolean isDigit(char sign) {
    return sign >= '0' && sign <= '9';
  }

  /** Whether a sign is in `\p{XDigit}`. */
  static boolean isHexDigit(char sign) {
    return isDigit(sign) || (sign >= 'a' && sign <= 'f') || (sign >= 'A' && sign <= 'F');
  }

  /** Whether a sign is in `\w`. */
  static boolean isWord(char sign) {
    return isDigit(sign) || (sign >= 'a' && sign <= 'z') || (sign >= 'A' && sign <= 'Z') || sign == '_';
  }

  /** Whether every sign of a text, from one place to before another, is an ASCII digit; none is. */
  static boolean isDigits(String text, int from, int to) {
    for (int place = from; place < to; place++) if (!isDigit(text.charAt(place))) return false;
    return true;
  }

  /** Whether a text holds two hex digits at a place. */
  static boolean isHexPair(String text, int place) {
    return place + 1 < text.length() && isHexDigit(text.charAt(place)) && isHexDigit(text.charAt(place + 1));
  }
}
