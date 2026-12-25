package cloud.debraighter.hexagon.documents;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.DateTimeException;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/** Turns a value of the data into a cell of the model, and a cell into the text that a document shows. */
final class Values {
  private static final int MONEY_DIGITS = 2;
  /** A key that JavaScript takes for the index of a list: a whole number below 2^32 - 1, written without a leading zero. */
  private static final Pattern INDEX = Pattern.compile("0|[1-9]\\d{0,9}");
  private static final long MOST_INDEXES = 4294967295L;
  /** How deep the maps and lists of a definition, a theme, a shape or the data may lie in one another. */
  private static final int MOST_NESTED = 100;
  private static final int PERCENT_DIGITS = 1;
  private static final Pattern ISO_DAY = Pattern.compile("\\d{4}-\\d\\d-\\d\\d");
  /** A day, and after it a time that is left out, so no time zone moves the day. */
  private static final Pattern DAY = Pattern.compile("(\\d{4})-(\\d\\d)-(\\d\\d)(?:T[^\\n\\r\\u2028\\u2029]*)?");
  /** The reference's calendar takes a year below this for one of the twentieth century, and so refuses it. */
  private static final int FIRST_YEAR = 100;
  /** The white space that the reference trims: that of JavaScript, which holds the no-break space. */
  static final String SPACE = "\\t\\n\\u000B\\f\\r \\u00A0\\u1680\\u2000-\\u200A\\u2028\\u2029\\u202F\\u205F\\u3000\\uFEFF";
  private static final Pattern LEADING_SPACE = Pattern.compile("^[" + SPACE + "]+");
  /** The reference writes a number plainly from this power of ten on, and below the upper one. */
  private static final int LEAST_PLAIN_POWER = -6;
  private static final int MOST_PLAIN_POWER = 21;
  private static final List<String> NUMERIC = List.of("number", "int", "money", "percent");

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
    if (value instanceof String text && ("date".equals(format) || (format == null && ISO_DAY.matcher(text).matches()))) return new Cell(day(text), "date");
    if (value instanceof LocalDate) return new Cell(value, "date");
    // A parser of YAML may hand over a day as a date of Java.
    if (value instanceof java.util.Date date) return new Cell(date.toInstant().atOffset(ZoneOffset.UTC).toLocalDate(), "date");
    if ("date".equals(format) && value != null) throw new IllegalArgumentException("format \"date\" needs a day as YYYY-MM-DD, not " + json(value));
    if (value instanceof Number number && !Double.isFinite(number.doubleValue())) throw new IllegalArgumentException(text(value) + " is not a number that can be shown");
    if (value instanceof Map || value instanceof List) throw new IllegalArgumentException("an object or a list cannot be shown as a value");
    // A zero has no sign to show.
    Object plain = value instanceof Number number ? Double.valueOf(number.doubleValue() == 0 ? 0.0 : number.doubleValue()) : value;
    if (format != null && NUMERIC.contains(format) && plain != null && !(plain instanceof Double)) {
      throw new IllegalArgumentException("format \"" + format + "\" needs a number, not \"" + text(plain) + "\"");
    }
    // An amount of money is held as it is shown, so a total of the data equals the lines that a reader adds up.
    if ("money".equals(format) && plain instanceof Double amount) return new Cell(rounded(amount, MONEY_DIGITS).doubleValue(), format);
    if (format != null) return new Cell(plain, format);
    return new Cell(plain, plain instanceof Double number ? (whole(number) ? "int" : "number") : "text");
  }

  /** The day as the text writes it. A day that no calendar holds is refused. */
  static LocalDate day(String text) {
    java.util.regex.Matcher day = DAY.matcher(text);
    try {
      if (day.matches() && Integer.parseInt(day.group(1)) >= FIRST_YEAR) {
        return LocalDate.of(Integer.parseInt(day.group(1)), Integer.parseInt(day.group(2)), Integer.parseInt(day.group(3)));
      }
    } catch (DateTimeException e) {
      // refused below, as a text that is no day is
    }
    throw new IllegalArgumentException("\"" + text + "\" is not a date");
  }

  static String trimmed(String text) {
    return trimmedEnd(LEADING_SPACE.matcher(text).replaceFirst(""));
  }

  /** Read from the end sign by sign: a pattern would try each run of spaces inside the text once per space. */
  static String trimmedEnd(String text) {
    int end = text.length();
    while (end > 0 && isSpace(text.charAt(end - 1))) end--;
    return text.substring(0, end);
  }

  /** The signs of {@link #SPACE}. */
  private static boolean isSpace(char sign) {
    return switch (sign) {
      case '\t', '\n', '\u000B', '\f', '\r', ' ', '\u00A0', '\u1680', '\u2028', '\u2029', '\u202F', '\u205F', '\u3000', '\uFEFF' -> true;
      default -> sign >= '\u2000' && sign <= '\u200A';
    };
  }

  static String shown(Cell cell, Map<String, Object> theme) {
    Object value = cell.value();
    if (value == null) return "";
    if (value instanceof Boolean yes) return yes ? "✓" : "–";
    if (value instanceof LocalDate day) return Written.day(day, LocaleForms.of(theme.get("locale")));
    if (!(value instanceof Double number) || cell.format().equals("text")) return text(value);
    // Only a number and a day are written in the form of the locale, so a text asks for none.
    LocaleForms.Form form = LocaleForms.of(theme.get("locale"));
    return switch (cell.format()) {
      case "money" -> theme.get("currency") + " " + Written.number(number, MONEY_DIGITS, form, theme);
      case "percent" -> Written.percent(number, PERCENT_DIGITS, form, theme);
      case "int" -> Written.number(number, 0, form, theme);
      default -> Written.number(number, MONEY_DIGITS, form, theme);
    };
  }

  /** Half away from zero on the shortest decimal form of the double, as the reference and a spreadsheet round. */
  private static BigDecimal rounded(double number, int digits) {
    return new BigDecimal(Double.toString(number)).setScale(digits, RoundingMode.HALF_UP);
  }

  private static boolean whole(double number) {
    return number == Math.rint(number) && !Double.isInfinite(number);
  }

  /** The text of a value as the reference writes it: 5 and not 5.0, and a list by its entries. */
  static String text(Object value) {
    if (value instanceof Number number) return numberText(number.doubleValue());
    if (value instanceof List<?> list) return list.stream().map(entry -> entry == null ? "" : text(entry)).collect(java.util.stream.Collectors.joining(","));
    if (value instanceof Map) return "[object Object]";
    return String.valueOf(value);
  }

  /** A number as JavaScript writes it: its shortest digits, plain between 1e-6 and 1e21 and with an exponent outside. */
  private static String numberText(double number) {
    if (Double.isNaN(number)) return "NaN";
    if (Double.isInfinite(number)) return number > 0 ? "Infinity" : "-Infinity";
    if (number == 0) return "0";
    BigDecimal exact = new BigDecimal(Double.toString(Math.abs(number))).stripTrailingZeros();
    String digits = exact.unscaledValue().toString();
    int power = digits.length() - exact.scale(); // the number is 0.digits times ten to this power
    String sign = number < 0 ? "-" : "";
    if (power > MOST_PLAIN_POWER || power <= LEAST_PLAIN_POWER) {
      String rest = digits.length() > 1 ? "." + digits.substring(1) : "";
      return sign + digits.charAt(0) + rest + "e" + (power > 0 ? "+" : "-") + Math.abs(power - 1);
    }
    if (power <= 0) return sign + "0." + "0".repeat(-power) + digits;
    if (power >= digits.length()) return sign + digits + "0".repeat(power - digits.length());
    return sign + digits.substring(0, power) + "." + digits.substring(power);
  }

  /** A value as a refusal names it, in the form of JSON. Where the data holds no value, the reference names none. */
  static String json(Object value) {
    return value == null ? "undefined" : jsonOf(value);
  }

  private static String jsonOf(Object value) {
    if (value == null) return "null";
    if (value instanceof String text) return quoted(text);
    if (value instanceof Number number) return Double.isFinite(number.doubleValue()) ? numberText(number.doubleValue()) : "null";
    if (value instanceof List<?> list) return list.stream().map(Values::jsonOf).collect(java.util.stream.Collectors.joining(",", "[", "]"));
    if (value instanceof Map<?, ?> map) {
      return map.entrySet().stream().map(member -> quoted(String.valueOf(member.getKey())) + ":" + jsonOf(member.getValue()))
          .collect(java.util.stream.Collectors.joining(",", "{", "}"));
    }
    return String.valueOf(value);
  }

  private static String quoted(String text) {
    StringBuilder out = new StringBuilder("\"");
    for (char sign : text.toCharArray()) {
      switch (sign) {
        case '"' -> out.append("\\\"");
        case '\\' -> out.append("\\\\");
        case '\n' -> out.append("\\n");
        case '\r' -> out.append("\\r");
        case '\t' -> out.append("\\t");
        case '\b' -> out.append("\\b");
        case '\f' -> out.append("\\f");
        default -> out.append(sign < ' ' ? String.format("\\u%04x", (int) sign) : String.valueOf(sign));
      }
    }
    return out.append('"').toString();
  }

  /** Whether an `if` shows its block: nothing, false, 0, an empty text and an empty list do not. */
  static boolean holds(Object value) {
    if (value == null || Boolean.FALSE.equals(value) || "".equals(value)) return false;
    if (value instanceof Number number) return number.doubleValue() != 0 && !Double.isNaN(number.doubleValue());
    return !(value instanceof List<?> list) || !list.isEmpty();
  }

  /** The members of an object of the data, by their names. */
  /**
   * A definition as JavaScript holds it: in every object, a key that is a whole number stands before the others, in
   * the order of the numbers. So both implementations meet the mistakes of a definition in one order.
   */
  static Object ordered(Object value) {
    if (value instanceof List<?> list) return list.stream().map(Values::ordered).collect(java.util.stream.Collectors.toCollection(java.util.ArrayList::new));
    if (!(value instanceof Map<?, ?> map)) return value;
    Map<String, Object> ordered = new LinkedHashMap<>();
    map.keySet().stream().map(String::valueOf).filter(Values::isIndex).sorted(java.util.Comparator.comparingLong(Long::parseLong))
        .forEach(key -> ordered.put(key, null));
    map.forEach((key, member) -> ordered.put(String.valueOf(key), ordered(member)));
    return ordered;
  }

  /**
   * Refuses a value whose maps and lists lie deeper in one another than a reader may follow. It walks level by
   * level, so a value of any depth is refused by these words and not by the stack. A map or a list is walked once,
   * where it is first met: a value that holds one twice, or itself, costs no more and is not refused for that.
   */
  static void refuseTooDeep(Object value, String what) {
    refuseTooDeep(value, what, MOST_NESTED);
  }

  /** The same with a depth of its own, for a value such as a model, which lies deeper than its definition. */
  static void refuseTooDeep(Object value, String what, int mostNested) {
    Set<Object> met = Collections.newSetFromMap(new IdentityHashMap<>());
    List<Object> level = newContainers(List.of(value == null ? "" : value), met);
    for (int depth = 1; !level.isEmpty(); depth++) {
      if (depth > mostNested) throw new IllegalArgumentException(what + ": nested too deep");
      List<Object> members = new ArrayList<>();
      for (Object container : level) members.addAll(container instanceof Map<?, ?> map ? map.values() : (List<?>) container);
      level = newContainers(members, met);
    }
  }

  private static List<Object> newContainers(List<?> values, Set<Object> met) {
    List<Object> containers = new ArrayList<>();
    for (Object value : values) if ((value instanceof Map || value instanceof List) && met.add(value)) containers.add(value);
    return containers;
  }

  private static boolean isIndex(String key) {
    return INDEX.matcher(key).matches() && Long.parseLong(key) < MOST_INDEXES;
  }

  static Map<String, Object> object(Map<?, ?> map) {
    Map<String, Object> object = new LinkedHashMap<>();
    map.forEach((name, member) -> object.put(String.valueOf(name), member));
    return object;
  }
}
