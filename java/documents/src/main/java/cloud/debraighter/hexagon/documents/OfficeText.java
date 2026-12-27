package cloud.debraighter.hexagon.documents;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** How a value of a model enters a file of Word or Excel, and the measures that the two programs share. */
final class OfficeText {
  static final double MILLIMETRES_PER_INCH = 25.4;
  /** A screen counts 96 pixels to the inch. */
  static final int PIXELS_PER_INCH = 96;
  /** The unit in which both programs measure a picture. */
  static final int UNITS_PER_PIXEL = 9525;
  private static final char FIRST_PLAIN_SIGN = ' ';
  private static final char DELETE = 127;
  private static final char FIRST_NO_SIGN = '\uFFFE';

  private OfficeText() {}

  /** A text as the content of an element or the value of an attribute. A sign that XML does not allow is left out, or the file would be damaged. */
  static String markup(String text) {
    StringBuilder markup = new StringBuilder(text.length());
    for (int index = 0; index < text.length(); index++) {
      char sign = text.charAt(index);
      switch (sign) {
        case '&' -> markup.append("&amp;");
        case '<' -> markup.append("&lt;");
        case '>' -> markup.append("&gt;");
        case '"' -> markup.append("&quot;");
        case '\'' -> markup.append("&apos;");
        case '\t', '\n', '\r' -> markup.append(sign);
        default -> {
          if (sign >= FIRST_PLAIN_SIGN && sign != DELETE && sign < FIRST_NO_SIGN) markup.append(sign);
        }
      }
    }
    return markup.toString();
  }

  /** The text of runs, without their looks. */
  static String plain(List<Object> runs) {
    return runs.stream().map(run -> HtmlText.text(HtmlText.object(run).get("text"))).collect(Collectors.joining());
  }

  /** A header and a footer stand half way into their margin. */
  static double bandMargin(double margin) {
    return margin / 2;
  }

  static double number(Object value, String what) {
    double number = value instanceof Number given ? given.doubleValue() : Double.NaN;
    if (!Double.isFinite(number)) throw new IllegalArgumentException(what + " must be a number");
    return number;
  }

  static int level(Map<String, Object> heading) {
    double level = heading.get("level") instanceof Number given ? given.doubleValue() : Double.NaN;
    if (!(level >= 1 && level <= Integer.MAX_VALUE && level == Math.rint(level))) {
      throw new IllegalArgumentException("the level of a heading must be a whole number from 1");
    }
    return (int) level;
  }
}
