package cloud.debraighter.hexagon.documents;

import java.util.List;
import java.util.Map;

/** The fields and the table of a document in Word. */
final class WordTables {
  /** Signs; the lines of a row taller than a page vanish unless the row may break. */
  private static final int LONGEST_WHOLE_CELL = 500;
  /** The part of the width that the labels of fields take at least, and at most. */
  private static final double LEAST_LABEL_SHARE = 0.28;
  private static final double MOST_LABEL_SHARE = 0.5;
  /** Twips per point of the size of the font, for a sign of a label. */
  private static final int LABEL_SIGN_WIDTH = 12;
  /** Twips of the paragraph that Word asks for after a table of rows. */
  private static final int GAP_AFTER = 240;

  private WordTables() {}

  /** Word calls a table without a row damaged, so fields without an entry write nothing. */
  static String fields(Map<String, Object> block, long width, Map<String, Object> theme) {
    List<Map<String, Object>> fields = HtmlText.list(block.get("rows")).stream().map(HtmlText::object).toList();
    if (fields.isEmpty()) return "";
    double size = OfficeText.number(theme.get("size"), "the size of the theme");
    double widest = width * LEAST_LABEL_SHARE;
    for (Map<String, Object> field : fields) widest = Math.max(widest, HtmlText.text(field.get("label")).length() * size * LABEL_SIGN_WIDTH);
    long label = Math.round(Math.min(width * MOST_LABEL_SHARE, widest));
    long value = width - label;
    StringBuilder rows = new StringBuilder();
    for (Map<String, Object> field : fields) {
      String name = WordGrid.cellOfText(HtmlText.text(field.get("label")), label, new WordGrid.Look(false, WordText.Look.colored(Measures.LABEL_COLOR), null, null));
      String shown = WordGrid.cellOfText(OfficeCell.of(field.get("cell")).shown(theme), value, new WordGrid.Look(false, WordText.PLAIN, null, null));
      rows.append(WordGrid.row(name + shown, false, false));
    }
    return WordGrid.table(new long[] {label, value}, rows.toString(), false) + WordText.gap(GAP_AFTER);
  }

  static String table(OfficeTable table, long width) {
    if (table.columns().isEmpty()) return "";
    long[] sizes = WordColumnWidths.of(table, width);
    StringBuilder rows = new StringBuilder(head(table, sizes));
    for (List<OfficeCell> row : table.rows()) rows.append(body(table, sizes, row));
    if (table.totals() != null) rows.append(totals(table, sizes));
    return WordGrid.table(sizes, rows.toString(), true) + WordText.gap(GAP_AFTER);
  }

  private static long size(long[] sizes, int column) {
    return column < sizes.length ? sizes[column] : 0;
  }

  private static String head(OfficeTable table, long[] sizes) {
    String color = HtmlText.hexColor(table.theme().get("color"));
    StringBuilder cells = new StringBuilder();
    for (int column = 0; column < sizes.length; column++) {
      WordGrid.Look look = new WordGrid.Look(table.isRight(column), WordText.Look.bold(Measures.WHITE), color, null);
      cells.append(WordGrid.cellOfText(table.columns().get(column).label(), sizes[column], look));
    }
    return WordGrid.row(cells.toString(), false, true);
  }

  private static String body(OfficeTable table, long[] sizes, List<OfficeCell> row) {
    List<String> texts = row.stream().map(cell -> cell.shown(table.theme())).toList();
    StringBuilder cells = new StringBuilder();
    for (int column = 0; column < texts.size(); column++) {
      cells.append(WordGrid.cellOfText(texts.get(column), size(sizes, column), new WordGrid.Look(table.isRight(column), WordText.PLAIN, null, null)));
    }
    return WordGrid.row(cells.toString(), texts.stream().anyMatch(text -> text.length() >= LONGEST_WHOLE_CELL), false);
  }

  private static String totals(OfficeTable table, long[] sizes) {
    String color = HtmlText.hexColor(table.theme().get("color"));
    StringBuilder cells = new StringBuilder();
    for (int column = 0; column < table.totals().size(); column++) {
      OfficeCell total = table.total(column);
      String text = total != null ? total.shown(table.theme()) : column == 0 ? table.totalLabel() : "";
      cells.append(WordGrid.cellOfText(text, size(sizes, column), new WordGrid.Look(table.isRight(column), WordText.Look.bold(null), null, color)));
    }
    return WordGrid.row(cells.toString(), false, false);
  }
}
