package cloud.debraighter.hexagon.documents;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** The fields and the table of a document as tables of a page. */
final class HtmlTables {
  private HtmlTables() {}

  /**
   * What a cell of the model shows, in the words and signs of the theme. The cell is written as the model holds it and
   * not built anew, so a value that no build answers, such as an amount that is not rounded, shows as it is. A day
   * is the one value that JSON holds in another form: the text of a cell of the format date.
   */
  private static String shown(Object cell, Map<String, Object> theme) {
    Map<String, Object> held = HtmlText.object(cell);
    String format = String.valueOf(held.get("format"));
    Object value = held.get("value");
    if (value instanceof String day && format.equals("date")) value = Values.day(day);
    if (value instanceof Number number) value = number.doubleValue();
    return HtmlText.markup(Values.shown(new Values.Cell(value, format), theme));
  }

  static String fields(Map<String, Object> fields, Map<String, Object> theme) {
    List<String> rows = new ArrayList<>();
    for (Object row : HtmlText.list(fields.get("rows"))) {
      Map<String, Object> field = HtmlText.object(row);
      rows.add("<tr><th scope=\"row\">" + HtmlText.markup(field.get("label")) + "</th><td>" + shown(field.get("cell"), theme) + "</td></tr>");
    }
    return "<table class=\"fields\">\n" + String.join("\n", rows) + "\n</table>";
  }

  private static String numericClass(List<Object> columns, int index) {
    boolean numeric = index < columns.size() && Boolean.TRUE.equals(HtmlText.object(columns.get(index)).get("numeric"));
    return numeric ? " class=\"is-numeric\"" : "";
  }

  private static String head(List<Object> columns) {
    StringBuilder cells = new StringBuilder();
    for (int index = 0; index < columns.size(); index++) {
      cells.append("<th scope=\"col\"").append(numericClass(columns, index)).append('>').append(HtmlText.markup(HtmlText.object(columns.get(index)).get("label"))).append("</th>");
    }
    return "<thead><tr>" + cells + "</tr></thead>";
  }

  private static String bodyRow(List<Object> columns, List<Object> row, Map<String, Object> theme) {
    StringBuilder cells = new StringBuilder();
    for (int index = 0; index < row.size(); index++) {
      cells.append("<td").append(numericClass(columns, index)).append('>').append(shown(row.get(index), theme)).append("</td>");
    }
    return "<tr>" + cells + "</tr>";
  }

  private static String body(List<Object> columns, List<Object> rows, Map<String, Object> theme) {
    return "<tbody>\n" + rows.stream().map(row -> bodyRow(columns, HtmlText.list(row), theme)).collect(Collectors.joining("\n")) + "\n</tbody>";
  }

  /** The word for the total stands in the first column, where that column holds no total of its own. */
  private static String foot(Map<String, Object> table, List<Object> columns, List<Object> totals, Map<String, Object> theme) {
    StringBuilder cells = new StringBuilder();
    for (int index = 0; index < columns.size(); index++) {
      Object total = index < totals.size() ? totals.get(index) : null;
      String text = total != null ? shown(total, theme) : index == 0 ? HtmlText.markup(table.get("totalLabel")) : "";
      cells.append("<td").append(numericClass(columns, index)).append('>').append(text).append("</td>");
    }
    return "<tfoot><tr>" + cells + "</tr></tfoot>";
  }

  static String table(Map<String, Object> table, Map<String, Object> theme) {
    List<Object> columns = HtmlText.list(table.get("columns"));
    List<String> parts = new ArrayList<>(List.of(head(columns), body(columns, HtmlText.list(table.get("rows")), theme)));
    if (table.containsKey("totals")) parts.add(foot(table, columns, HtmlText.list(table.get("totals")), theme));
    return "<table class=\"data\">\n" + String.join("\n", parts) + "\n</table>";
  }
}
