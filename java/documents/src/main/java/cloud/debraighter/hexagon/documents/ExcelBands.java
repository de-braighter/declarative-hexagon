package cloud.debraighter.hexagon.documents;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The header and the footer that Excel prints. It prints three texts per band, so blocks become left, centre and right.
 * It takes no image there.
 */
final class ExcelBands {
  private static final int LONGEST_BAND = 255;
  private static final List<String> SIDES = List.of("left", "center", "right");
  /** The marks by which Excel names the left, the centre and the right text of a band. */
  private static final Map<String, String> SECTION_MARKS = Map.of("left", "&L", "center", "&C", "right", "&R");
  private static final Map<String, String> PAGE_MARKS = Map.of("current", "&P", "total", "&N");

  private final Map<String, Object> theme;
  private final Map<String, List<String>> textsBySide = Map.of("left", new ArrayList<>(), "center", new ArrayList<>(), "right", new ArrayList<>());

  private ExcelBands(Map<String, Object> theme) {
    this.theme = theme;
  }

  static String of(Object blocks, Map<String, Object> theme) {
    ExcelBands bands = new ExcelBands(theme);
    for (Map<String, Object> block : ExcelColumns.objects(blocks)) bands.collect(block, "left");
    StringBuilder band = new StringBuilder();
    for (String side : SIDES) {
      List<String> texts = bands.textsBySide.get(side);
      if (!texts.isEmpty()) band.append(SECTION_MARKS.get(side)).append('&').append(Measures.SMALL_SIZE).append(' ').append(String.join("\n", texts));
    }
    if (band.length() > LONGEST_BAND) {
      throw new IllegalArgumentException("Excel allows at most " + LONGEST_BAND + " characters per header or footer, this one has " + band.length());
    }
    return band.toString();
  }

  /** An ampersand starts a mark of Excel, so one of the text is doubled. */
  private static String text(String text) {
    return text.replace("&", "&&");
  }

  private static String runs(Object runs) {
    StringBuilder text = new StringBuilder();
    for (Map<String, Object> run : ExcelColumns.objects(runs)) {
      text.append(run.get("page") != null ? HtmlText.chosen(PAGE_MARKS, run.get("page"), "the page of a run") : text(HtmlText.text(run.get("text"))));
    }
    return text.toString();
  }

  /** The first block of a row prints left, its last right, and any between in the centre. */
  private static String side(int index, int count) {
    return index == 0 ? "left" : index == count - 1 ? "right" : "center";
  }

  private void collect(Map<String, Object> block, String side) {
    switch (String.valueOf(block.get("kind"))) {
      case "heading", "paragraph" -> textsBySide.get(block.get("align") == null ? side : ExcelBlocks.alignment(block)).add(runs(block.get("runs")));
      case "list" -> HtmlText.list(block.get("items")).forEach(item -> textsBySide.get(side).add(runs(item)));
      case "fields" -> ExcelColumns.objects(block.get("rows"))
          .forEach(row -> textsBySide.get(side).add(text(HtmlText.text(row.get("label")) + ": " + OfficeCell.of(row.get("cell")).shown(theme))));
      case "row" -> {
        List<Map<String, Object>> cells = ExcelColumns.objects(block.get("cells"));
        for (int index = 0; index < cells.size(); index++) {
          for (Map<String, Object> child : ExcelColumns.objects(cells.get(index).get("blocks"))) collect(child, side(index, cells.size()));
        }
      }
      default -> { } // a picture, a table and a page break have no place in a band of Excel
    }
  }
}
