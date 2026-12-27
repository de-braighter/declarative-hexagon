package cloud.debraighter.hexagon.documents;

import cloud.debraighter.hexagon.documents.ExcelCells.Run;
import cloud.debraighter.hexagon.documents.ExcelColumns.Span;
import cloud.debraighter.hexagon.documents.ExcelStyles.Font;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Draws the blocks of a document on a sheet, one below the other. */
final class ExcelBlocks {
  private static final String POINT_MARK = "• ";
  private static final double PERCENT = 100;
  private static final Map<String, String> ALIGNMENTS = Map.of("left", "left", "center", "center", "right", "right");

  private final ExcelSheet sheet;
  private final ExcelCells cells;
  private final ExcelPictures pictures;

  ExcelBlocks(ExcelSheet sheet, ExcelPictures pictures) {
    this.sheet = sheet;
    this.cells = new ExcelCells(sheet);
    this.pictures = pictures;
  }

  void draw(Map<String, Object> block, Span span) {
    if (!(block.get("kind") instanceof String kind)) throw new IllegalArgumentException("a block of a document must name its kind");
    switch (kind) {
      case "heading" -> drawHeading(block, span);
      case "paragraph" -> drawParagraph(block, span);
      case "image" -> pictures.draw(block, span);
      case "row" -> drawRow(block, span);
      case "list" -> drawList(block, span);
      case "fields" -> drawFields(block, span);
      case "table" -> drawTable(OfficeTable.of(block, sheet.theme), span);
      case "pagebreak" -> sheet.breakPage();
      default -> throw new IllegalArgumentException("Excel knows no block of the kind \"" + kind + "\"");
    }
  }

  private static List<Run> runs(Object runs) {
    return HtmlText.list(runs).stream().map(Run::of).toList();
  }

  static String alignment(Map<String, Object> block) {
    return block.get("align") == null ? "left" : HtmlText.chosen(ALIGNMENTS, block.get("align"), "the alignment of a block");
  }

  private String color() {
    return HtmlText.hexColor(sheet.theme.get("color"));
  }

  private void drawHeading(Map<String, Object> block, Span span) {
    long size = Math.round(sheet.themeSize() * (Measures.headingPercent(OfficeText.level(block)) / PERCENT));
    cells.putText(runs(block.get("runs")), span, cells.font(true, color(), size), alignment(block));
  }

  /** One row of Excel per line, so that a long address does not stretch the row of its neighbour. */
  private void drawParagraph(Map<String, Object> block, Span span) {
    List<List<Run>> lines = new ArrayList<>(List.of(new ArrayList<>()));
    for (Run run : runs(block.get("runs"))) {
      String[] texts = run.text().split("\n", -1);
      for (int index = 0; index < texts.length; index++) {
        if (index > 0) lines.add(new ArrayList<>());
        lines.getLast().add(run.with(texts[index]));
      }
    }
    for (List<Run> line : lines) cells.putText(line, span, cells.font(false, null), alignment(block));
    sheet.row++;
  }

  private void drawList(Map<String, Object> block, Span span) {
    int number = 1;
    for (Object item : HtmlText.list(block.get("items"))) {
      List<Run> runs = new ArrayList<>(List.of(Run.ofText(Boolean.TRUE.equals(block.get("ordered")) ? number + ". " : POINT_MARK)));
      runs.addAll(runs(item));
      cells.putText(runs, span, cells.font(false, null), "left");
      number++;
    }
    sheet.row++;
  }

  /** Blocks side by side start in one row; the next block starts below the tallest of them. */
  private void drawRow(Map<String, Object> block, Span span) {
    List<Map<String, Object>> given = ExcelColumns.objects(block.get("cells"));
    List<Span> spans = ExcelColumns.spans(given, span);
    int start = sheet.row;
    int end = start;
    sheet.depth++;
    for (int index = 0; index < given.size(); index++) {
      sheet.row = start;
      for (Map<String, Object> child : ExcelColumns.objects(given.get(index).get("blocks"))) draw(child, spans.get(index));
      end = Math.max(end, sheet.row);
    }
    sheet.depth--;
    sheet.row = end;
  }

  private void drawFields(Map<String, Object> block, Span span) {
    for (Map<String, Object> field : ExcelColumns.objects(block.get("rows"))) {
      drawField(HtmlText.text(field.get("label")), OfficeCell.of(field.get("cell")), Span.ofColumn(span.from()), new Span(span.from() + 1, span.to()));
    }
    sheet.row++;
  }

  private void drawField(String name, OfficeCell cell, Span label, Span value) {
    cells.put(label.from(), OfficeCell.ofText(name), cells.font(false, Measures.LABEL_COLOR), 1);
    if (value.to() > value.from()) sheet.merge(value);
    List<String> pieces = cells.piecesOfValue(cell, value);
    OfficeCell shown = pieces.size() == 1 ? cell : new OfficeCell(new Values.Cell(pieces.getFirst(), cell.cell().format()), cell.formula(), cell.sum());
    cells.put(value.from(), shown, cells.font(false, null), 1).look.alignment = ExcelStyles.alignment("left", true, true);
    sheet.raise(Math.max(sheet.heightOf(name, label, sheet.themeSize()), sheet.heightOf(pieces.getFirst(), value, sheet.themeSize())));
    sheet.row++;
    for (String other : pieces.subList(1, pieces.size())) cells.putText(List.of(Run.ofText(other)), value, cells.font(false, null), "left");
  }

  private void drawTable(OfficeTable table, Span span) {
    drawHead(table, span);
    int firstRow = sheet.row;
    for (List<OfficeCell> row : table.rows()) drawBody(row, span);
    if (table.totals() != null) drawTotals(table, span, firstRow);
    sheet.row++;
  }

  private void drawHead(OfficeTable table, Span span) {
    for (int column = 0; column < table.columns().size(); column++) {
      ExcelSheet.Held cell = cells.put(span.from() + column, OfficeCell.ofText(table.columns().get(column).label()), cells.font(true, Measures.WHITE), 1);
      cell.look.fill = ExcelStyles.fill(color());
      cell.look.alignment = ExcelStyles.alignment(table.isRight(column) ? "right" : "left", false, false);
    }
    // Excel repeats one range of rows on each page, so only the one table of a sheet gets its head repeated, and not a
    // table beside another block, whose head would stand above the wrong rows.
    if (sheet.tables == 1 && sheet.depth == 0) sheet.repeatedRow = sheet.row;
    sheet.row++;
  }

  private void drawBody(List<OfficeCell> row, Span span) {
    double height = 0;
    for (int index = 0; index < row.size(); index++) {
      int column = span.from() + index;
      cells.put(column, row.get(index), cells.font(false, null), span.from()).look.border = ExcelStyles.lineBelow(Measures.RULE_COLOR);
      String text = row.get(index).value() instanceof String given ? given : "";
      height = Math.max(height, sheet.heightOf(text, Span.ofColumn(column), sheet.themeSize()));
    }
    // Excel fits the height of a row to its text itself, unless a block beside the table has set the height. Only then
    // does a text that wraps set it, or Excel would cut the text off.
    if (sheet.isRaised()) sheet.raise(height);
    sheet.row++;
  }

  /** @param firstRow the first row of the body, which a sum of a column starts at */
  private void drawTotals(OfficeTable table, Span span, int firstRow) {
    Font bold = cells.font(true, null);
    for (int index = 0; index < table.totals().size(); index++) {
      int column = span.from() + index;
      OfficeCell total = table.total(index);
      ExcelSheet.Held cell = cells.put(column, total != null ? total : OfficeCell.ofText(index == 0 ? table.totalLabel() : null), bold, span.from());
      if (total != null && total.sum() && !table.rows().isEmpty()) {
        String letters = ExcelColumns.letters(column);
        cell.formula = "SUM(" + letters + firstRow + ":" + letters + (sheet.row - 1) + ")";
        cell.value = total.value();
        cell.text = null;
      }
      cell.look.border = ExcelStyles.lineAbove(color());
    }
    sheet.row++;
  }
}
