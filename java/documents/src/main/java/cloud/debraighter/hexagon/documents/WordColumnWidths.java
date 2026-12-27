package cloud.debraighter.hexagon.documents;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.IntStream;

/** The widths of the columns of a table in Word, which lays out a table of fixed widths only. */
final class WordColumnWidths {
  /** Signs; a longer word may break, so it widens no column. */
  private static final int LONGEST_WHOLE_WORD = 20;
  /** Twips, left and right of the text of a cell. */
  private static final int CELL_PADDING = 160;
  /** Twips per point of the size of the font, for a wide sign of a bold font without serifs. */
  private static final double SIGN_WIDTH = 12.5;
  /** A column of numbers or days that needs less than this part of the page keeps its width. */
  private static final int FIRM_SHARE = 4;
  private static final Pattern SPACES = Pattern.compile("[" + Values.SPACE + "]+");

  private final OfficeTable table;
  private final double width;
  private final double[] least;

  private WordColumnWidths(OfficeTable table, double width) {
    this.table = table;
    this.width = width;
    this.least = IntStream.range(0, table.columns().size()).mapToDouble(this::leastWidth).toArray();
  }

  /** No short word, amount or day breaks while the page has room; the rest goes by weight. */
  static long[] of(OfficeTable table, double width) {
    WordColumnWidths widths = new WordColumnWidths(table, width);
    double[] sizes = sum(widths.least) >= width ? widths.narrowed() : widths.shared();
    return Arrays.stream(sizes).mapToLong(size -> (long) Math.floor(size)).toArray();
  }

  private static int longestWord(String text) {
    return Arrays.stream(SPACES.split(text, -1)).mapToInt(word -> Math.min(LONGEST_WHOLE_WORD, word.length())).max().orElse(0);
  }

  /** The signs of a cell that must not break: a word of a text, the whole of an amount or a day. */
  private static int unbrokenSigns(OfficeCell cell, Map<String, Object> theme) {
    if (cell == null) return 0;
    String shown = cell.shown(theme);
    return cell.isText() ? longestWord(shown) : shown.length();
  }

  /** The width below which a column breaks a short word, an amount or a day. */
  private double leastWidth(int column) {
    int signs = longestWord(table.columns().get(column).label());
    if (table.totals() != null) {
      if (column == 0) signs = Math.max(signs, longestWord(table.totalLabel()));
      signs = Math.max(signs, unbrokenSigns(table.total(column), table.theme()));
    }
    for (List<OfficeCell> row : table.rows()) signs = Math.max(signs, unbrokenSigns(column < row.size() ? row.get(column) : null, table.theme()));
    return CELL_PADDING + SIGN_WIDTH * OfficeText.number(table.theme().get("size"), "the size of the theme") * signs;
  }

  private boolean isFirm(int column) {
    return least[column] < width / FIRM_SHARE && table.rows().stream().noneMatch(row -> column < row.size() && row.get(column).isText());
  }

  /**
   * The widths of a table that needs more than the page has. Texts give way first, since a broken amount or day
   * misleads more than a broken word.
   */
  private double[] narrowed() {
    double needed = sum(least);
    double kept = IntStream.range(0, least.length).filter(this::isFirm).mapToDouble(column -> least[column]).reduce(0, Double::sum);
    double soft = needed - kept;
    if (soft > 0 && width - kept > soft / 2) {
      return IntStream.range(0, least.length).mapToDouble(column -> isFirm(column) ? least[column] : (width - kept) * least[column] / soft).toArray();
    }
    return Arrays.stream(least).map(size -> width * size / needed).toArray();
  }

  /**
   * The widths of a table that the page has room for: a column whose share by weight is below its least keeps the
   * least, and the others share what is left.
   */
  private double[] shared() {
    double[] sizes = least.clone();
    int[] open = IntStream.range(0, least.length).toArray();
    double room = width;
    while (true) {
      double weights = 0;
      for (int column : open) weights += table.columns().get(column).weight();
      double unit = weights;
      double free = room;
      int[] narrow = Arrays.stream(open).filter(column -> free * table.columns().get(column).weight() / unit < least[column]).toArray();
      if (narrow.length == 0) {
        for (int column : open) sizes[column] = free * table.columns().get(column).weight() / unit;
        return sizes;
      }
      open = Arrays.stream(open).filter(column -> Arrays.stream(narrow).noneMatch(taken -> taken == column)).toArray();
      room -= Arrays.stream(narrow).mapToDouble(column -> least[column]).reduce(0, Double::sum);
    }
  }

  /** Added from left to right, as the other implementation adds: the stream's own sum rounds in another way. */
  private static double sum(double[] numbers) {
    return Arrays.stream(numbers).reduce(0, Double::sum);
  }
}
