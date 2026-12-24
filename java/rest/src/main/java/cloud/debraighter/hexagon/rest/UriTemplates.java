package cloud.debraighter.hexagon.rest;

/**
 * The format uri-template, which networknt 1.5.9 judges by a pattern that repeats a group once per sign. Java's engine
 * recurses once per repetition, so a template of about 1,500 signs overflowed the stack. The scan here reads literals,
 * escapes and expressions in turn, as the pattern does, without a stack.
 */
final class UriTemplates {
  static final String PATTERN =
      "^([^\\p{Cntrl}\"'%<>\\^`\\{|\\}]|%\\p{XDigit}{2}|\\{[+#./;?&=,!@|]?((\\w|%\\p{XDigit}{2})(\\.?(\\w|%\\p{XDigit}{2}))*"
          + "(:[1-9]\\d{0,3}|\\*)?)(,((\\w|%\\p{XDigit}{2})(\\.?(\\w|%\\p{XDigit}{2}))*(:[1-9]\\d{0,3}|\\*)?))*\\})*$";
  private static final String NOT_LITERAL = "\"'%<>^`{|}";
  private static final String OPERATORS = "+#./;?&=,!@|";
  private static final int MOST_PREFIX_DIGITS = 4;
  private static final int ESCAPE_LENGTH = 3;
  private static final int NOWHERE = -1;

  private UriTemplates() {}

  static boolean isUriTemplate(String text) {
    int place = 0;
    while (place != NOWHERE && place < text.length()) place = afterPartOf(text, place);
    return place != NOWHERE;
  }

  /** The place after the literal, escape or expression at a place, or nowhere if none stands there. */
  private static int afterPartOf(String text, int place) {
    char sign = text.charAt(place);
    if (sign == '{') return afterExpressionOf(text, place + 1);
    if (sign == '%') return JavaText.isHexPair(text, place + 1) ? place + ESCAPE_LENGTH : NOWHERE;
    return isControl(sign) || NOT_LITERAL.indexOf(sign) != -1 ? NOWHERE : place + 1;
  }

  private static boolean isControl(char sign) {
    return sign <= '\u001F' || sign == '\u007F';
  }

  /** The place after an expression whose brace stands before a place: an operator, variables between commas, a brace. */
  private static int afterExpressionOf(String text, int place) {
    int next = place < text.length() && OPERATORS.indexOf(text.charAt(place)) != -1 ? place + 1 : place;
    next = afterVariableOf(text, next);
    while (next != NOWHERE && next < text.length() && text.charAt(next) == ',') next = afterVariableOf(text, next + 1);
    return next != NOWHERE && next < text.length() && text.charAt(next) == '}' ? next + 1 : NOWHERE;
  }

  /** The place after a variable: names with single points between them, then a prefix or an explosion, if any. */
  private static int afterVariableOf(String text, int place) {
    int next = afterNameSignOf(text, place);
    if (next == NOWHERE) return NOWHERE;
    while (true) {
      int dotted = next < text.length() && text.charAt(next) == '.' ? next + 1 : next;
      int after = afterNameSignOf(text, dotted);
      if (after == NOWHERE) return afterModifierOf(text, next);
      next = after;
    }
  }

  /** The place after one sign of a name, a letter, digit or underscore, or an escape; or nowhere. */
  private static int afterNameSignOf(String text, int place) {
    if (place >= text.length()) return NOWHERE;
    if (JavaText.isWord(text.charAt(place))) return place + 1;
    return text.charAt(place) == '%' && JavaText.isHexPair(text, place + 1) ? place + ESCAPE_LENGTH : NOWHERE;
  }

  /** The place after {@code *}, or a colon and a prefix of 1 to 4 digits without a leading zero, if one stands there. */
  private static int afterModifierOf(String text, int place) {
    if (place >= text.length()) return place;
    if (text.charAt(place) == '*') return place + 1;
    if (text.charAt(place) != ':') return place;
    int first = place + 1;
    if (first >= text.length() || text.charAt(first) < '1' || text.charAt(first) > '9') return NOWHERE;
    int end = first + 1;
    while (end < text.length() && end - first < MOST_PREFIX_DIGITS && JavaText.isDigit(text.charAt(end))) end++;
    return end;
  }
}
