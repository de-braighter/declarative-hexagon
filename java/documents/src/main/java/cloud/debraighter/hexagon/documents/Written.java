package cloud.debraighter.hexagon.documents;

import cloud.debraighter.hexagon.documents.LocaleForms.Form;
import cloud.debraighter.hexagon.documents.LocaleForms.Sizes;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;

/** A number and a day as the text of a locale, written from the table of the forms alone. */
final class Written {
  private static final int PERCENT_SHIFT = 2;

  private Written() {}

  /** The Latin digits of a text as the digits of the form. */
  private static String localDigits(String text, Form form) {
    StringBuilder local = new StringBuilder();
    text.codePoints().forEach(sign -> local.appendCodePoint(sign >= '0' && sign <= '9' ? form.digits()[sign - '0'] : sign));
    return local.toString();
  }

  /** The digits before the decimal point in groups, from the right: one of {@code first}, then of {@code next}. */
  private static String grouped(String whole, Sizes sizes, Form form, String sign) {
    if (whole.length() < sizes.first() + sizes.least()) return localDigits(whole, form);
    Deque<String> groups = new ArrayDeque<>();
    groups.push(whole.substring(whole.length() - sizes.first()));
    String rest = whole.substring(0, whole.length() - sizes.first());
    while (rest.length() > sizes.next()) {
      groups.push(rest.substring(rest.length() - sizes.next()));
      rest = rest.substring(0, rest.length() - sizes.next());
    }
    groups.push(rest);
    return localDigits(String.join("\u0000", groups), form).replace("\u0000", sign);
  }

  /**
   * Half away from zero on the shortest decimal digits of the double, which Java and JavaScript agree on, without
   * zeros at the end beyond {@code least}.
   */
  private static String decimal(double number, int least, int most, int shift, Sizes sizes, Form form, Map<String, Object> theme) {
    BigDecimal rounded = new BigDecimal(Double.toString(Math.abs(number))).movePointRight(shift).setScale(most, RoundingMode.HALF_UP);
    BigDecimal shown = rounded.stripTrailingZeros();
    String[] parts = shown.setScale(Math.max(least, Math.max(shown.scale(), 0))).toPlainString().split("\\.");
    String group = theme.get("group") instanceof String sign ? sign : form.group();
    String point = theme.get("decimal") instanceof String sign ? sign : form.decimal();
    return grouped(parts[0], sizes, form, group) + (parts.length > 1 ? point + localDigits(parts[1], form) : "");
  }

  /** A number below zero keeps its sign also where it rounds to zero, as a spreadsheet shows it. */
  private static String sign(double number, Form form) {
    return number < 0 ? form.minus() : "";
  }

  static String number(double number, int digits, Form form, Map<String, Object> theme) {
    return sign(number, form) + decimal(number, digits, digits, 0, form.sizes(), form, theme);
  }

  /** A share as a percentage: 0.125 is written as 12.5 with the sign of the locale. */
  static String percent(double share, int most, Form form, Map<String, Object> theme) {
    return sign(share, form) + form.percent() + decimal(share, 0, most, PERCENT_SHIFT, form.percentSizes(), form, theme) + form.percentEnd();
  }

  /** The day in the calendar of ISO 8601, whatever calendar the locale counts in. */
  static String day(LocalDate day, Form form) {
    String text = form.day().replace("{d}", String.format("%02d", day.getDayOfMonth())).replace("{m}", String.format("%02d", day.getMonthValue()))
        .replace("{y}", String.valueOf(day.getYear()));
    return localDigits(text, form);
  }
}
