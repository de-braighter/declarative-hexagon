package cloud.debraighter.hexagon.documents;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * A cell of a model as a file of an office program holds it.
 *
 * @param formula the parts of its formula, each a text or a reference to a column of the same row, or null
 * @param sum whether the cell is a total that is the sum of its column
 */
record OfficeCell(Values.Cell cell, List<Object> formula, boolean sum) {

  /** The cell that the model holds, or null where it holds none. JSON holds a day as a text. */
  static OfficeCell of(Object given) {
    if (given == null) return null;
    Map<String, Object> held = HtmlText.object(given);
    String format = String.valueOf(held.get("format"));
    Object value = held.get("value");
    if (value instanceof String day && format.equals("date")) value = Values.day(day);
    if (value instanceof Number number) value = number.doubleValue();
    return new OfficeCell(new Values.Cell(value, format), held.get("formula") == null ? null : HtmlText.list(held.get("formula")), Boolean.TRUE.equals(held.get("sum")));
  }

  static OfficeCell ofText(String text) {
    return new OfficeCell(new Values.Cell(text, "text"), null, false);
  }

  Object value() {
    return cell.value();
  }

  boolean isText() {
    return value() instanceof String;
  }

  boolean isDay() {
    return value() instanceof LocalDate;
  }

  String shown(Map<String, Object> theme) {
    return Values.shown(cell, theme);
  }
}
