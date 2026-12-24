package cloud.debraighter.hexagon.rest;

/**
 * The format style, which networknt 1.5.9 judges by the pattern {@code \s*(.+?):\s*([^;]+);?}. Java's engine needs
 * time that grows with the square of a text for it, 37 seconds for 100,000 signs, so the scan here asks the same.
 */
final class Styles {
  private Styles() {}

  /**
   * Whether a text is a style: a colon with a name before it, past the leading blanks, that holds no line end, and a
   * value after it that holds no {@code ;} but at the end of the text.
   */
  static boolean isStyle(String text) {
    int blanks = leadingBlanksOf(text);
    int[] lastLineEnds = lastLineEndsOf(text);
    int valueEnd = text.endsWith(";") ? text.length() - 1 : text.length();
    int lastSemicolon = valueEnd == 0 ? -1 : text.lastIndexOf(';', valueEnd - 1);
    for (int colon = text.indexOf(':'); colon != -1; colon = text.indexOf(':', colon + 1)) {
      if (isNamedAt(colon, blanks, lastLineEnds) && valueEnd - colon - 1 >= 1 && lastSemicolon < colon) return true;
    }
    return false;
  }

  private static boolean isNamedAt(int colon, int blanks, int[] lastLineEnds) {
    return colon > 0 && lastLineEnds[colon] < Math.min(blanks, colon - 1);
  }

  private static int leadingBlanksOf(String text) {
    int count = 0;
    while (count < text.length() && JavaText.isBlank(text.charAt(count))) count++;
    return count;
  }

  /** For each place, the place of the last line end before it, or -1. */
  private static int[] lastLineEndsOf(String text) {
    int[] lastLineEnds = new int[text.length() + 1];
    lastLineEnds[0] = -1;
    for (int place = 0; place < text.length(); place++) {
      lastLineEnds[place + 1] = JavaText.isLineEnd(text.charAt(place)) ? place : lastLineEnds[place];
    }
    return lastLineEnds;
  }
}
