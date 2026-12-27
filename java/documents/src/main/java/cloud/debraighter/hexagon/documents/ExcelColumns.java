package cloud.debraighter.hexagon.documents;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/** The columns of a sheet: how many a block needs, which of them the blocks of a row get, and how wide each is. */
final class ExcelColumns {
  /** Widths are characters of the default font, as Excel counts them. */
  private static final int DEFAULT_WIDTH = 14;
  private static final int WIDEST_FIELD = 40;
  private static final int NARROWEST_VALUE = 14;
  /** The room that a cell leaves around its text. */
  private static final int PADDING = 2;
  /** The empty column between two blocks side by side. */
  private static final int GAP_WIDTH = 3;
  private static final int FIELD_COLUMNS = 2;
  /** The width of a sheet without a table, about that of an upright page. */
  private static final int PAGE_WIDTH = 90;
  private static final int LETTERS = 26;

  private final Map<String, Object> theme;
  private final double[] widths;

  private ExcelColumns(Map<String, Object> theme, int count) {
    this.theme = theme;
    this.widths = new double[count];
  }

  /** The columns from..to of a sheet, counted from 1, both included. */
  record Span(int from, int to) {
    static Span ofColumn(int column) {
      return new Span(column, column);
    }
  }

  /** The name of a column, such as AB for the column 28. */
  static String letters(int column) {
    StringBuilder letters = new StringBuilder();
    for (int rest = column; rest > 0; rest = (rest - 1) / LETTERS) letters.insert(0, (char) ('A' + (rest - 1) % LETTERS));
    return letters.toString();
  }

  static List<Map<String, Object>> objects(Object list) {
    return HtmlText.list(list).stream().map(HtmlText::object).toList();
  }

  private static int neededByCell(Map<String, Object> cell) {
    return objects(cell.get("blocks")).stream().mapToInt(ExcelColumns::needed).reduce(1, Math::max);
  }

  /** The columns a block needs at least. The blocks of a row stand one empty column apart. */
  private static int needed(Map<String, Object> block) {
    return switch (String.valueOf(block.get("kind"))) {
      case "table" -> HtmlText.list(block.get("columns")).size();
      case "fields" -> FIELD_COLUMNS;
      case "row" -> {
        List<Map<String, Object>> cells = objects(block.get("cells"));
        yield cells.stream().mapToInt(ExcelColumns::neededByCell).sum() + cells.size() - 1;
      }
      default -> 1;
    };
  }

  /** A column that is left over goes to the cell whose share lacks most. */
  private static int[] counts(List<Map<String, Object>> cells, int columns) {
    int[] counts = cells.stream().mapToInt(ExcelColumns::neededByCell).toArray();
    for (int free = columns - Arrays.stream(counts).sum(); free > 0 && counts.length > 0; free--) {
      int poorest = 0;
      double most = Double.NEGATIVE_INFINITY;
      for (int index = 0; index < counts.length; index++) {
        double lack = OfficeText.number(cells.get(index).get("share"), "the share of a cell of a row") * columns - counts[index];
        if (lack > most) {
          poorest = index;
          most = lack;
        }
      }
      counts[poorest]++;
    }
    return counts;
  }

  /** Shares the columns of a span among the cells of a row, with one empty column between two cells. */
  static List<Span> spans(List<Map<String, Object>> cells, Span span) {
    List<Span> spans = new ArrayList<>();
    int next = span.from();
    for (int count : counts(cells, span.to() - span.from() + 1 - (cells.size() - 1))) {
      spans.add(new Span(next, next + count - 1));
      next += count + 1;
    }
    return spans;
  }

  private void widen(int column, double width) {
    widths[column - 1] = Math.max(widths[column - 1], width);
  }

  private void measure(Map<String, Object> block, Span span) {
    switch (String.valueOf(block.get("kind"))) {
      case "table" -> {
        int column = span.from();
        for (Map<String, Object> given : objects(block.get("columns"))) widen(column++, OfficeText.number(given.get("weight"), "the weight of a column") + PADDING);
      }
      case "fields" -> {
        for (Map<String, Object> field : objects(block.get("rows"))) {
          int value = OfficeCell.of(field.get("cell")).shown(theme).length() + PADDING;
          widen(span.from(), Math.min(WIDEST_FIELD, HtmlText.text(field.get("label")).length() + PADDING));
          widen(span.from() + 1, Math.max(NARROWEST_VALUE, Math.min(WIDEST_FIELD, value)));
        }
      }
      case "row" -> {
        List<Map<String, Object>> cells = objects(block.get("cells"));
        List<Span> spans = spans(cells, span);
        for (int index = 0; index < cells.size(); index++) {
          Span inner = spans.get(index);
          if (index > 0) widen(inner.from() - 1, GAP_WIDTH);
          objects(cells.get(index).get("blocks")).forEach(child -> measure(child, inner));
        }
      }
      default -> { } // any other block takes the widths that the columns have
    }
  }

  private static boolean holdsTable(Map<String, Object> block) {
    if ("table".equals(block.get("kind"))) return true;
    return "row".equals(block.get("kind")) && objects(block.get("cells")).stream().anyMatch(cell -> objects(cell.get("blocks")).stream().anyMatch(ExcelColumns::holdsTable));
  }

  /** The widths of the columns of a sheet. Without a table, the last column fills the page. */
  static double[] widths(List<Map<String, Object>> blocks, Map<String, Object> theme) {
    ExcelColumns columns = new ExcelColumns(theme, blocks.stream().mapToInt(ExcelColumns::needed).reduce(FIELD_COLUMNS, Math::max));
    double[] widths = columns.widths;
    blocks.forEach(block -> columns.measure(block, new Span(1, widths.length)));
    for (int index = 0; index < widths.length; index++) widths[index] = widths[index] == 0 ? DEFAULT_WIDTH : widths[index];
    if (blocks.stream().noneMatch(ExcelColumns::holdsTable)) {
      widths[widths.length - 1] += Math.max(0, PAGE_WIDTH - Arrays.stream(widths).reduce(0, Double::sum));
    }
    return widths;
  }
}
