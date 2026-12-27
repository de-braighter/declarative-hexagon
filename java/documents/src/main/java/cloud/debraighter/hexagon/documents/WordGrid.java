package cloud.debraighter.hexagon.documents;

import java.util.Arrays;
import java.util.stream.Collectors;

/** A table without outer lines, by which Word shows fields, tables and blocks side by side. */
final class WordGrid {
  private static final String NO_LINE = "w:val=\"none\" w:color=\"auto\" w:sz=\"0\"";
  /** Eighths of a point. */
  private static final int TOTAL_LINE_SIZE = 8;
  private static final int RULE_SIZE = 4;
  /** Twips above and below, and left and right, of the text of a cell. */
  private static final String CELL_MARGINS = margins(60, 80, 80);

  private WordGrid() {}

  /** What a cell shows beside its text. @param fill the colour behind it, or null @param line the colour of a line above it, or null */
  record Look(boolean right, WordText.Look run, String fill, String line) {}

  private static String margin(String side, long twips) {
    return "<w:" + side + " w:type=\"dxa\" w:w=\"" + twips + "\"/>";
  }

  private static String margins(int upright, int left, long right) {
    return "<w:tcMar>" + margin("top", upright) + margin("left", left) + margin("bottom", upright) + margin("right", right) + "</w:tcMar>";
  }

  private static String line(String side, String line) {
    return "<w:" + side + " " + line + "/>";
  }

  private static String single(String color, int size) {
    return "w:val=\"single\" w:color=\"" + color + "\" w:sz=\"" + size + "\"";
  }

  private static String cell(long width, String look, String content) {
    return "<w:tc><w:tcPr><w:tcW w:type=\"dxa\" w:w=\"" + width + "\"/>" + look + "</w:tcPr>" + content + "</w:tc>";
  }

  /** A cell that holds blocks, with nothing around them but the gap to the next cell. */
  static String cellOfBlocks(String blocks, long width, long gap) {
    return cell(width, margins(0, 0, gap), blocks);
  }

  static String cellOfText(String text, long width, Look look) {
    String top = look.line() == null ? NO_LINE : single(look.line(), TOTAL_LINE_SIZE);
    String borders = "<w:tcBorders>" + line("top", top) + line("left", NO_LINE) + line("right", NO_LINE) + "</w:tcBorders>";
    String fill = look.fill() == null ? "" : "<w:shd w:fill=\"" + look.fill() + "\" w:color=\"auto\" w:val=\"clear\"/>";
    String align = "<w:jc w:val=\"" + (look.right() ? "right" : "left") + "\"/>";
    return cell(width, borders + fill + CELL_MARGINS, WordText.paragraph(align, WordText.text(text, look.run())));
  }

  /** @param mayBreak whether a page may end inside of the row @param isHead whether each page repeats the row */
  static String row(String cells, boolean mayBreak, boolean isHead) {
    return "<w:tr><w:trPr><w:cantSplit" + (mayBreak ? " w:val=\"off\"" : "") + "/>" + (isHead ? "<w:tblHeader/>" : "") + "</w:trPr>" + cells + "</w:tr>";
  }

  /** The one row of blocks side by side. */
  static String rowOfBlocks(String cells) {
    return "<w:tr>" + cells + "</w:tr>";
  }

  /** @param hasRules whether a line stands between two rows */
  static String table(long[] widths, String rows, boolean hasRules) {
    String columns = Arrays.stream(widths).mapToObj(width -> "<w:gridCol w:w=\"" + width + "\"/>").collect(Collectors.joining());
    String borders = line("top", NO_LINE) + line("left", NO_LINE) + line("bottom", NO_LINE) + line("right", NO_LINE)
        + line("insideH", hasRules ? single(Measures.RULE_COLOR, RULE_SIZE) : NO_LINE) + line("insideV", NO_LINE);
    return "<w:tbl><w:tblPr><w:tblW w:type=\"dxa\" w:w=\"" + Arrays.stream(widths).sum() + "\"/><w:tblBorders>" + borders
        + "</w:tblBorders><w:tblLayout w:type=\"fixed\"/></w:tblPr><w:tblGrid>" + columns + "</w:tblGrid>" + rows + "</w:tbl>";
  }
}
