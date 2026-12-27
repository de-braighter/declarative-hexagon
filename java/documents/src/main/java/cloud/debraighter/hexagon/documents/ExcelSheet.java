package cloud.debraighter.hexagon.documents;

import cloud.debraighter.hexagon.documents.ExcelColumns.Span;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Pattern;

/** The rows and cells of one sheet, and where the next block goes. */
final class ExcelSheet {
  /** Excel shows no row higher than 409 points; a text is cut into rows of at most 400. */
  static final int HIGHEST_ROW = 400;
  private static final int HIGHEST_ROW_OF_EXCEL = 409;
  private static final int LONGEST_TEXT = 32767;
  private static final int SHOWN_START = 40;
  /** Excel counts the width of a column in characters of a font of 10 points. */
  private static final int POINTS_PER_CHARACTER = 10;
  /** A word that wraps leaves room behind it. */
  private static final double FILLED_SHARE = 0.9;
  /** The height of a line, as a multiple of the size of its font. */
  private static final double LINE_HEIGHT = 1.4;
  /** The number of 1 January 1970 in the calendar of Excel. */
  private static final int FIRST_DAY = 25569;
  /** A column of this width is one that nothing is said about. */
  private static final int UNSAID_WIDTH = 9;
  private static final int LAST_COLUMN = 16838;
  /** Excel reads _x0041_ as the letter A, so the underscore of such a text is written that way itself. */
  private static final Pattern CODED_SIGN = Pattern.compile("_(?=x[0-9A-Fa-f]{4}_)");

  /** What a cell holds: a stored text, a number, a formula with its result, or nothing. */
  static final class Held {
    ExcelStyles.Look look = new ExcelStyles.Look();
    /** The text as the file stores it, or null. */
    String text;
    String formula;
    /** The number, or the result of the formula. */
    Object value;
    /** The first cell of the merged ones that this cell belongs to, or null. */
    String mergedInto;
  }

  private static final class Row {
    double height;
    final TreeMap<Integer, Held> cells = new TreeMap<>();
  }

  final Map<String, Object> theme;
  final double[] widths;
  /** The number of tables that stand in no row of blocks. */
  final long tables;
  /** The row that the next block starts in, counted from 1; drawing a block moves it on. */
  int row = 1;
  /** How many rows of blocks stand around the block that is drawn. */
  int depth;
  /** The row that each page repeats, or 0. */
  int repeatedRow;
  private final TreeMap<Integer, Row> rows = new TreeMap<>();
  /** The rows that a page ends after, in the order in which they were met. */
  private final List<Integer> breaks = new ArrayList<>();

  ExcelSheet(Map<String, Object> theme, double[] widths, long tables) {
    this.theme = theme;
    this.widths = widths;
    this.tables = tables;
  }

  double themeSize() {
    return OfficeText.number(theme.get("size"), "the size of the theme");
  }

  Held cell(int column) {
    return rows.computeIfAbsent(row, unknown -> new Row()).cells.computeIfAbsent(column, unknown -> new Held());
  }

  String address(int column) {
    return ExcelColumns.letters(column) + row;
  }

  /** Makes the cells of a span in the current row one, with one look. */
  void merge(Span span) {
    Held first = cell(span.from());
    for (int column = span.from() + 1; column <= span.to(); column++) {
      Held other = cell(column);
      other.mergedInto = address(span.from());
      other.look = first.look;
    }
  }

  double widthOf(Span span) {
    return Arrays.stream(widths, span.from() - 1, Math.max(span.from() - 1, span.to())).reduce(0, Double::sum);
  }

  /** Makes the current row at least this high, in points, and no higher than Excel shows a row. */
  void raise(double height) {
    Row current = rows.computeIfAbsent(row, unknown -> new Row());
    current.height = Math.min(HIGHEST_ROW_OF_EXCEL, Math.max(current.height, height));
  }

  boolean isRaised() {
    return rows.containsKey(row) && rows.get(row).height > 0;
  }

  /** Excel does not fit the height of merged cells itself, so the height is reckoned from the text. */
  double heightOf(String text, Span span, double size) {
    double characters = widthOf(span) * POINTS_PER_CHARACTER * FILLED_SHARE / size;
    double lines = 0;
    for (String line : text.split("\n", -1)) lines += Math.max(1, Math.ceil(line.length() / characters));
    return lines * size * LINE_HEIGHT;
  }

  /** A page ends after a row once only: Excel takes no second break at one row. */
  void breakPage() {
    int last = row - 1;
    if (last >= 1 && !breaks.contains(last)) breaks.add(last);
  }

  /** The text as Excel reads it back unchanged. */
  static String stored(String text) {
    if (text.length() > LONGEST_TEXT) {
      throw new IllegalArgumentException("Excel allows at most " + LONGEST_TEXT + " characters per cell, the text \"" + text.substring(0, SHOWN_START) + "…\" has " + text.length());
    }
    return CODED_SIGN.matcher(text.replace("\uFFFE", "").replace("\uFFFF", "")).replaceAll("_x005F_");
  }

  private static String value(Object value) {
    if (value instanceof LocalDate day) return "<v>" + (day.toEpochDay() + FIRST_DAY) + "</v>";
    if (value instanceof Boolean yes) return "<v>" + (yes ? 1 : 0) + "</v>";
    if (value instanceof String text) return "<v>" + OfficeText.markup(text) + "</v>";
    return value == null ? "" : "<v>" + Values.text(value) + "</v>";
  }

  private static String cellXml(String address, Held cell, ExcelStyles styles) {
    StringBuilder xml = new StringBuilder("<c r=\"" + address + "\" s=\"" + styles.numberOf(cell.look) + "\"");
    if (cell.mergedInto != null) return xml.append("/>").toString();
    if (cell.text != null) return xml.append(" t=\"s\"><v>").append(styles.numberOfText(cell.text)).append("</v></c>").toString();
    if (cell.formula != null) {
      String type = cell.value instanceof String ? " t=\"str\"" : cell.value instanceof Boolean ? " t=\"b\"" : "";
      return xml.append(type).append("><f>").append(OfficeText.markup(cell.formula)).append("</f>").append(value(cell.value)).append("</c>").toString();
    }
    return cell.value == null ? xml.append("/>").toString() : xml.append('>').append(value(cell.value)).append("</c>").toString();
  }

  /** The rows of the sheet with their cells, and after them the merged ones. */
  String cellsXml(ExcelStyles styles) {
    if (rows.isEmpty()) return "<sheetData/>";
    StringBuilder xml = new StringBuilder("<sheetData>");
    Map<String, String> lastByFirst = new LinkedHashMap<>();
    rows.forEach((number, held) -> {
      if (held.height == 0 && held.cells.isEmpty()) return;
      xml.append("<row r=\"").append(number).append('"');
      if (held.height > 0) xml.append(" ht=\"").append(Values.text(held.height)).append("\" customHeight=\"1\"");
      if (!held.cells.isEmpty()) xml.append(" spans=\"").append(held.cells.firstKey()).append(':').append(held.cells.lastKey()).append('"');
      xml.append(" x14ac:dyDescent=\"0.25\"").append(held.cells.isEmpty() ? "/>" : ">");
      held.cells.forEach((column, cell) -> {
        String address = ExcelColumns.letters(column) + number;
        xml.append(cellXml(address, cell, styles));
        if (cell.mergedInto != null) lastByFirst.put(cell.mergedInto, address);
      });
      if (!held.cells.isEmpty()) xml.append("</row>");
    });
    xml.append("</sheetData>");
    if (!lastByFirst.isEmpty()) {
      xml.append("<mergeCells count=\"").append(lastByFirst.size()).append("\">");
      lastByFirst.forEach((first, last) -> xml.append("<mergeCell ref=\"").append(first).append(':').append(last).append("\"/>"));
      xml.append("</mergeCells>");
    }
    return xml.toString();
  }

  /** The first and the last cell of the sheet. */
  String dimension() {
    TreeSet<Integer> columns = new TreeSet<>();
    rows.values().forEach(held -> columns.addAll(held.cells.keySet()));
    if (columns.isEmpty()) columns.add(1); // a row may hold a picture alone
    int first = rows.isEmpty() ? 1 : rows.firstKey();
    return ExcelColumns.letters(columns.first()) + first + ":" + ExcelColumns.letters(columns.last()) + (rows.isEmpty() ? 1 : rows.lastKey());
  }

  /** The widths of the columns; neighbours of one width are named once. */
  String columnsXml() {
    StringBuilder xml = new StringBuilder();
    for (int first = 0, next; first < widths.length; first = next) {
      next = first + 1;
      while (next < widths.length && widths[next] == widths[first]) next++;
      if (widths[first] == UNSAID_WIDTH) continue;
      xml.append("<col min=\"").append(first + 1).append("\" max=\"").append(next).append("\" width=\"").append(Values.text(widths[first])).append("\" customWidth=\"1\"/>");
    }
    return xml.isEmpty() ? "" : "<cols>" + xml + "</cols>";
  }

  String breaksXml() {
    if (breaks.isEmpty()) return "";
    StringBuilder xml = new StringBuilder("<rowBreaks count=\"" + breaks.size() + "\" manualBreakCount=\"" + breaks.size() + "\">");
    for (int last : breaks) xml.append("<brk id=\"").append(last).append("\" max=\"").append(LAST_COLUMN).append("\" man=\"1\"/>");
    return xml.append("</rowBreaks>").toString();
  }
}
