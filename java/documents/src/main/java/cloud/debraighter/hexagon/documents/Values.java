package cloud.debraighter.hexagon.documents;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.NumberFormat;
import java.time.LocalDate;
import java.text.DecimalFormatSymbols;
import java.time.chrono.IsoChronology;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.time.format.FormatStyle;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/** Turns a value of the data into a cell of the model, and a cell into the text that a document shows. */
final class Values {
  private static final int MONEY_DIGITS = 2;
  private static final int PERCENT_DIGITS = 1;
  private static final Pattern ISO_DAY = Pattern.compile("\\d{4}-\\d\\d-\\d\\d");
  private static final List<String> NUMERIC = List.of("number", "int", "money", "percent");
  /** Above this a double holds no fraction, and the reference writes it with an exponent. */
  private static final double LARGEST_PLAIN = 1e21;

  private Values() {}

  /** A value with its format. The value is a text, a Double, a Boolean, a LocalDate or null. */
  record Cell(Object value, String format) {
    boolean numeric() {
      return value instanceof Double && !format.equals("text");
    }

    Map<String, Object> json() {
      Map<String, Object> json = new LinkedHashMap<>();
      json.put("value", value instanceof LocalDate day ? day.toString() : value);
      json.put("format", format);
      return json;
    }
  }

  static Cell cell(Object value, String format) {
    if (value instanceof String text && ("date".equals(format) || (format == null && ISO_DAY.matcher(text).matches()))) {
      try {
        return new Cell(LocalDate.parse(text), "date");
      } catch (DateTimeParseException e) {
        throw new IllegalArgumentException("\"" + text + "\" is not a date");
      }
    }
    if (value instanceof Map || value instanceof List) throw new IllegalArgumentException("an object or a list cannot be shown as a value");
    Object plain = value instanceof Number number ? Double.valueOf(number.doubleValue()) : value;
    if (format != null && NUMERIC.contains(format) && plain != null && !(plain instanceof Double)) {
      throw new IllegalArgumentException("format \"" + format + "\" needs a number, not \"" + text(plain) + "\"");
    }
    // An amount of money is held as it is shown, so a total of the data equals the lines that a reader adds up.
    if ("money".equals(format) && plain instanceof Double amount) return new Cell(rounded(amount, MONEY_DIGITS).doubleValue(), format);
    if (format != null) return new Cell(plain, format);
    return new Cell(plain, plain instanceof Double number ? (whole(number) ? "int" : "number") : "text");
  }

  static String shown(Cell cell, Map<String, Object> theme) {
    Object value = cell.value();
    if (value == null) return "";
    if (value instanceof Boolean yes) return yes ? "✓" : "–";
    Locale locale = Locale.forLanguageTag(String.valueOf(theme.get("locale")));
    if (value instanceof LocalDate day) return DateTimeFormatter.ofPattern(dayPattern(locale), locale).format(day);
    if (!(value instanceof Double number) || cell.format().equals("text")) return text(value);
    return switch (cell.format()) {
      case "money" -> theme.get("currency") + " " + decimal(number, theme, locale, MONEY_DIGITS, MONEY_DIGITS);
      case "percent" -> percent(number, theme, locale);
      case "int" -> decimal(number, theme, locale, 0, 0);
      default -> decimal(number, theme, locale, MONEY_DIGITS, MONEY_DIGITS);
    };
  }

  /** Half away from zero on the shortest decimal form of the double, as the reference and a spreadsheet round. */
  private static BigDecimal rounded(double number, int digits) {
    return new BigDecimal(Double.toString(number)).setScale(digits, RoundingMode.HALF_UP);
  }

  /**
   * The day with two digits for day and month and the whole year, in the order of the locale: its short form, widened.
   * Java resolves no such template for every locale, so the short pattern is the source.
   */
  private static String dayPattern(Locale locale) {
    String brief = DateTimeFormatterBuilder.getLocalizedDateTimePattern(FormatStyle.SHORT, null, IsoChronology.INSTANCE, locale);
    return brief.replaceAll("d+", "dd").replaceAll("M+", "MM").replaceAll("y+", "y");
  }

  /** The signs that the theme names replace those of the locale, so the text does not follow the locale data of this Java. */
  private static NumberFormat signed(NumberFormat format, Map<String, Object> theme) {
    if (format instanceof DecimalFormat decimal) {
      DecimalFormatSymbols signs = decimal.getDecimalFormatSymbols();
      if (theme.get("group") instanceof String group && group.length() == 1) signs.setGroupingSeparator(group.charAt(0));
      if (theme.get("decimal") instanceof String point && point.length() == 1) signs.setDecimalSeparator(point.charAt(0));
      decimal.setDecimalFormatSymbols(signs);
      decimal.setRoundingMode(RoundingMode.HALF_UP);
    }
    return format;
  }

  private static String decimal(double number, Map<String, Object> theme, Locale locale, int least, int most) {
    NumberFormat format = signed(NumberFormat.getNumberInstance(locale), theme);
    format.setMinimumFractionDigits(least);
    format.setMaximumFractionDigits(most);
    return format.format(new BigDecimal(Double.toString(number)));
  }

  private static String percent(double share, Map<String, Object> theme, Locale locale) {
    NumberFormat format = signed(NumberFormat.getPercentInstance(locale), theme);
    format.setMaximumFractionDigits(PERCENT_DIGITS);
    return format.format(new BigDecimal(Double.toString(share)));
  }

  private static boolean whole(double number) {
    return number == Math.rint(number) && !Double.isInfinite(number);
  }

  /** The text of a value as the reference writes it: 5 and not 5.0. */
  static String text(Object value) {
    if (value instanceof Double number && whole(number) && Math.abs(number) < LARGEST_PLAIN) return BigDecimal.valueOf(number).toBigInteger().toString();
    if (value instanceof Double number) return new BigDecimal(Double.toString(number)).toPlainString();
    return value == null ? "undefined" : value.toString();
  }

  /** A value as a refusal names it. */
  static String json(Object value) {
    return value instanceof String text ? "\"" + text.replace("\\", "\\\\").replace("\"", "\\\"") + "\"" : text(value);
  }

  /** Whether an `if` shows its block: nothing, false, 0, an empty text and an empty list do not. */
  static boolean holds(Object value) {
    if (value == null || Boolean.FALSE.equals(value) || "".equals(value)) return false;
    if (value instanceof Number number) return number.doubleValue() != 0 && !Double.isNaN(number.doubleValue());
    return !(value instanceof List<?> list) || !list.isEmpty();
  }

  /** The members of an object of the data, by their names. */
  static Map<String, Object> object(Map<?, ?> map) {
    Map<String, Object> object = new LinkedHashMap<>();
    map.forEach((name, member) -> object.put(String.valueOf(name), member));
    return object;
  }
}
