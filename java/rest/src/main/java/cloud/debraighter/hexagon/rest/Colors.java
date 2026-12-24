package cloud.debraighter.hexagon.rest;

import java.util.Set;

/**
 * The format color, which networknt 1.5.9 judges by a pattern whose percentages repeat a group once per value. Java's
 * engine recurses once per repetition, so a text of about 2,700 signs overflowed the stack. The scan here asks what the
 * pattern asks: three to six hex digits, a name, or {@code rgb(…)} of three numbers or of three runs of percentages.
 */
final class Colors {
  private static final String CHANNEL = "\\b([0-9]|[1-9][0-9]|1[0-9][0-9]|2[0-4][0-9]|25[0-5])\\b";
  private static final String SHARE = "(\\d?\\d%|100%)+";
  static final String PATTERN = "(#?([0-9A-Fa-f]{3,6})\\b)|(aqua)|(black)|(blue)|(fuchsia)|(gray)|(green)|(lime)|(maroon)"
      + "|(navy)|(olive)|(orange)|(purple)|(red)|(silver)|(teal)|(white)|(yellow)"
      + "|(rgb\\(\\s*" + CHANNEL + "\\s*,\\s*" + CHANNEL + "\\s*,\\s*" + CHANNEL + "\\s*\\))"
      + "|(rgb\\(\\s*" + SHARE + "\\s*,\\s*" + SHARE + "\\s*,\\s*" + SHARE + "\\s*\\))";
  private static final Set<String> NAMES = Set.of("aqua", "black", "blue", "fuchsia", "gray", "green", "lime", "maroon",
      "navy", "olive", "orange", "purple", "red", "silver", "teal", "white", "yellow");
  private static final int FEWEST_HEX_DIGITS = 3;
  private static final int MOST_HEX_DIGITS = 6;
  private static final int MOST_CHANNEL = 255;
  private static final int MOST_CHANNEL_DIGITS = 3;
  private static final int MOST_SHARE_DIGITS = 2;
  private static final String WHOLE = "100";
  private static final String OPENING = "rgb(";
  private static final int CHANNELS = 3;

  private Colors() {}

  /** Whether a text is a colour as {@link #PATTERN} reads one: a name, a hex colour, or {@code rgb} of three channels. */
  static boolean isColor(String text) {
    return isHexColor(text) || NAMES.contains(text) || isRgb(text);
  }

  private static boolean isHexColor(String text) {
    int start = text.startsWith("#") ? 1 : 0;
    int digits = text.length() - start;
    if (digits < FEWEST_HEX_DIGITS || digits > MOST_HEX_DIGITS) return false;
    for (int place = start; place < text.length(); place++) if (!JavaText.isHexDigit(text.charAt(place))) return false;
    return true;
  }

  private static boolean isRgb(String text) {
    if (!text.startsWith(OPENING) || !text.endsWith(")") || text.length() < OPENING.length() + 1) return false;
    String[] values = text.substring(OPENING.length(), text.length() - 1).split(",", -1);
    if (values.length != CHANNELS) return false;
    boolean channels = true;
    boolean shares = true;
    for (String value : values) {
      String core = trimmedOf(value);
      channels &= isChannel(core);
      shares &= isShares(core);
    }
    return channels || shares;
  }

  /** A text without Java's blanks at its ends. */
  private static String trimmedOf(String text) {
    int start = 0;
    int end = text.length();
    while (start < end && JavaText.isBlank(text.charAt(start))) start++;
    while (end > start && JavaText.isBlank(text.charAt(end - 1))) end--;
    return text.substring(start, end);
  }

  /** Whether a text is a number from 0 to 255 without a leading zero. */
  private static boolean isChannel(String text) {
    if (text.isEmpty() || text.length() > MOST_CHANNEL_DIGITS || !JavaText.isDigits(text, 0, text.length())) return false;
    return (text.length() == 1 || text.charAt(0) != '0') && Integer.parseInt(text) <= MOST_CHANNEL;
  }

  /** Whether a text is one or more percentages, each of one or two digits or 100, written one after another. */
  private static boolean isShares(String text) {
    if (!text.endsWith("%")) return false;
    int start = 0;
    while (start < text.length()) {
      int sign = text.indexOf('%', start);
      if (!isShare(text.substring(start, sign))) return false;
      start = sign + 1;
    }
    return true;
  }

  private static boolean isShare(String digits) {
    boolean isShort = !digits.isEmpty() && digits.length() <= MOST_SHARE_DIGITS;
    return (isShort || digits.equals(WHOLE)) && JavaText.isDigits(digits, 0, digits.length());
  }
}
