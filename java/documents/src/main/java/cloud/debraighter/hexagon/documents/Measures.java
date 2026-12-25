package cloud.debraighter.hexagon.documents;

/**
 * The measures that every form of a document shares, so that one document looks alike whichever implementation writes
 * it. They equal those of node/documents/src/measures.ts; the shared pages of conformance/documents hold the two equal.
 */
final class Measures {
  /** The text of headers and footers: its size in points and its colour. */
  static final int SMALL_SIZE = 8;
  static final String SMALL_COLOR = "666666";
  /** The colour of the label of a field. */
  static final String LABEL_COLOR = "666666";
  /** The colour of the line between two rows of a table. */
  static final String RULE_COLOR = "CCCCCC";
  static final String WHITE = "FFFFFF";
  /** Millimetres between the cells of a row. */
  static final int GAP = 5;
  /** The size of a heading of level 1, 2 and 3 in percent of the size of the text; a deeper one has the last. */
  private static final int[] HEADING_PERCENTS = {180, 135, 110};

  private Measures() {}

  static int headingPercent(int level) {
    return HEADING_PERCENTS[Math.min(level, HEADING_PERCENTS.length) - 1];
  }
}
