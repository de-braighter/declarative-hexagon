package cloud.debraighter.hexagon.documents;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The table of a document.
 *
 * @param totals the totals, null in a column without one, or null where the table has none at all
 */
record OfficeTable(List<Column> columns, List<List<OfficeCell>> rows, List<OfficeCell> totals, String totalLabel, Map<String, Object> theme) {

  record Column(String label, boolean numeric, double weight) {}

  static OfficeTable of(Map<String, Object> block, Map<String, Object> theme) {
    List<Column> columns = HtmlText.list(block.get("columns")).stream().map(HtmlText::object)
        .map(column -> new Column(HtmlText.text(column.get("label")), Boolean.TRUE.equals(column.get("numeric")), OfficeText.number(column.get("weight"), "the weight of a column")))
        .toList();
    List<List<OfficeCell>> rows = HtmlText.list(block.get("rows")).stream().map(OfficeTable::cells).toList();
    return new OfficeTable(columns, rows, block.get("totals") == null ? null : cells(block.get("totals")), HtmlText.text(block.get("totalLabel")), theme);
  }

  private static List<OfficeCell> cells(Object given) {
    List<OfficeCell> cells = new ArrayList<>(); // a total may be null, which List.of refuses
    for (Object cell : HtmlText.list(given)) cells.add(OfficeCell.of(cell));
    return cells;
  }

  boolean isRight(int column) {
    return column < columns.size() && columns.get(column).numeric();
  }

  OfficeCell total(int column) {
    return column < totals.size() ? totals.get(column) : null;
  }
}
