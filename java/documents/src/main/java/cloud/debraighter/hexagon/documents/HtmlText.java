package cloud.debraighter.hexagon.documents;

import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * How a value of a model enters a page and its sheet, so that no value can end its place and add markup or a rule of
 * its own. A model need not come from {@link Documents#model}: it travels as JSON, and any program may make one.
 */
final class HtmlText {
  private static final int HUNDREDTHS = 100;
  /** The longest length that a page writes. */
  private static final int LONGEST = 100_000;
  private static final int HEXADECIMAL = 16;
  private static final Pattern HEX_COLOR = Pattern.compile("^#?([0-9A-Fa-f]{6})$");
  private static final String NO_MODEL = "the model of a document has not the form of schema/document-model.schema.json";

  private HtmlText() {}

  static String text(Object value) {
    if (!(value instanceof String text)) throw new IllegalArgumentException(NO_MODEL);
    return text;
  }

  /** A text as the content of an element or the value of an attribute in double quotes. */
  static String markup(Object value) {
    String text = text(value);
    StringBuilder markup = new StringBuilder(text.length());
    for (int index = 0; index < text.length(); index++) markup.append(markupSign(text.charAt(index)));
    return markup.toString();
  }

  private static String markupSign(char sign) {
    return switch (sign) {
      case '&' -> "&amp;";
      case '<' -> "&lt;";
      case '>' -> "&gt;";
      case '"' -> "&quot;";
      case '\'' -> "&#39;";
      default -> String.valueOf(sign);
    };
  }

  /** Letters and digits of ASCII, the space, the hyphen and the underscore need no escape in a sheet. */
  private static boolean plainInSheet(int sign) {
    return (sign >= 'A' && sign <= 'Z') || (sign >= 'a' && sign <= 'z') || (sign >= '0' && sign <= '9') || sign == ' ' || sign == '_' || sign == '-';
  }

  /** A text as a sheet quotes it. Every other sign is written by its number, so neither a quote nor the end of the sheet's element can stand in it. */
  static String sheet(Object value) {
    String text = text(value);
    StringBuilder quoted = new StringBuilder("\"");
    text.codePoints().forEach(sign -> {
      if (plainInSheet(sign)) quoted.appendCodePoint(sign);
      else quoted.append('\\').append(Integer.toString(sign, HEXADECIMAL)).append(' ');
    });
    return quoted.append('"').toString();
  }

  /** A length as a sheet computes it from a whole number of hundredths, such as {@code calc(1050pt/100)}, which every runtime writes alike. */
  static String length(Object amount, String unit, String what) {
    double number = amount instanceof Number given ? given.doubleValue() : Double.NaN;
    if (!(number >= 0 && number <= LONGEST)) throw new IllegalArgumentException(what + " must be a number from 0 to " + LONGEST);
    return "calc(" + Math.round(number * HUNDREDTHS) + unit + "/" + HUNDREDTHS + ")";
  }

  /** What a closed table holds for a value of the model, or a refusal. */
  static <T> T chosen(Map<String, T> table, Object key, String what) {
    if (!(key instanceof String name) || !table.containsKey(name)) {
      throw new IllegalArgumentException(what + " must be one of " + String.join(", ", table.keySet()));
    }
    return table.get(name);
  }

  /** The colour as six hexadecimal digits; a sheet takes no other form from a theme. */
  static String hexColor(Object color) {
    if (!(color instanceof String text)) throw new IllegalArgumentException("the colour of the theme must be a text");
    Matcher digits = HEX_COLOR.matcher(text);
    if (!digits.matches()) {
      throw new IllegalArgumentException("the colour \"" + color + "\" of the theme is not six hexadecimal digits, such as 1F3A5F");
    }
    return digits.group(1);
  }

  @SuppressWarnings("unchecked") // a model holds its objects as maps of texts
  static Map<String, Object> object(Object value) {
    if (!(value instanceof Map<?, ?>)) throw new IllegalArgumentException(NO_MODEL);
    return (Map<String, Object>) value;
  }

  @SuppressWarnings("unchecked") // a model holds its lists as lists
  static List<Object> list(Object value) {
    if (!(value instanceof List<?>)) throw new IllegalArgumentException(NO_MODEL);
    return (List<Object>) value;
  }
}
