package cloud.debraighter.hexagon.documents;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** The blocks of a document as the paragraphs and tables of Word. */
final class WordBlocks {
  /** The numbers under which Word counts the lists of points and those of numbers. */
  static final int LIST_OF_POINTS = 1;
  static final int LIST_OF_NUMBERS = 2;
  /** Twips after a paragraph, after one of a header or a footer, and after an item of a list. */
  private static final int SPACE_AFTER = 160;
  private static final int SMALL_SPACE_AFTER = 40;
  private static final int SPACE_AFTER_ITEM = 60;
  /** Twips of the paragraph that Word asks for after blocks side by side, and in a cell without a block. */
  private static final int THIN_GAP = 20;
  private static final int DEEPEST_HEADING = 3;
  private static final Map<String, String> ALIGNMENTS = Map.of("left", "left", "center", "center", "right", "right");
  private static final String PICTURE = "http://schemas.openxmlformats.org/drawingml/2006/picture";
  private static final String DRAWING = "http://schemas.openxmlformats.org/drawingml/2006/main";

  /** What all parts of one file share. Each list counts anew, so each takes a number of its own. */
  static final class Draft {
    final OfficeFile file;
    final Map<String, Object> theme;
    /** The kind of each list, in the order of their numbers. */
    final List<Integer> lists = new ArrayList<>();
    private int pictures;

    Draft(OfficeFile file, Map<String, Object> theme) {
      this.file = file;
      this.theme = theme;
    }
  }

  private final Draft draft;
  private final OfficeFile.Links links;
  private final boolean isBand;

  /** @param links the relationships of the part that the blocks stand in @param isBand whether that is a header or a footer */
  WordBlocks(Draft draft, OfficeFile.Links links, boolean isBand) {
    this.draft = draft;
    this.links = links;
    this.isBand = isBand;
  }

  /** @param width the width that the blocks have, in twips */
  String of(Object blocks, long width) {
    StringBuilder written = new StringBuilder();
    for (Object block : HtmlText.list(blocks)) written.append(block(HtmlText.object(block), width));
    return written.toString();
  }

  private String block(Map<String, Object> block, long width) {
    if (!(block.get("kind") instanceof String kind)) throw new IllegalArgumentException("a block of a document must name its kind");
    return switch (kind) {
      case "heading" -> heading(block);
      case "paragraph" -> WordText.paragraph(spaceAfter() + alignment(block), WordText.runs(block.get("runs"), look()));
      case "image" -> picture(block, width);
      case "row" -> sideBySide(block, width);
      case "list" -> list(block);
      case "fields" -> WordTables.fields(block, width, draft.theme);
      case "table" -> WordTables.table(OfficeTable.of(block, draft.theme), width);
      case "pagebreak" -> "<w:p><w:r><w:br w:type=\"page\"/></w:r></w:p>";
      default -> throw new IllegalArgumentException("Word knows no block of the kind \"" + kind + "\"");
    };
  }

  private WordText.Look look() {
    return isBand ? WordText.SMALL : WordText.PLAIN;
  }

  private static String spacing(int after) {
    return "<w:spacing w:after=\"" + after + "\"/>";
  }

  private String spaceAfter() {
    return spacing(isBand ? SMALL_SPACE_AFTER : SPACE_AFTER);
  }

  private static String alignment(Map<String, Object> block) {
    return block.get("align") == null ? "" : "<w:jc w:val=\"" + HtmlText.chosen(ALIGNMENTS, block.get("align"), "the alignment of a block") + "\"/>";
  }

  private static String heading(Map<String, Object> block) {
    int level = Math.min(OfficeText.level(block), DEEPEST_HEADING);
    return WordText.paragraph("<w:pStyle w:val=\"Heading" + level + "\"/>" + alignment(block), WordText.runs(block.get("runs"), WordText.PLAIN));
  }

  private String list(Map<String, Object> block) {
    draft.lists.add(Boolean.TRUE.equals(block.get("ordered")) ? LIST_OF_NUMBERS : LIST_OF_POINTS);
    String look = "<w:pStyle w:val=\"ListParagraph\"/><w:numPr><w:ilvl w:val=\"0\"/><w:numId w:val=\"" + draft.lists.size() + "\"/></w:numPr>" + spacing(SPACE_AFTER_ITEM);
    StringBuilder items = new StringBuilder();
    for (Object item : HtmlText.list(block.get("items"))) items.append(WordText.paragraph(look, WordText.runs(item, look())));
    return items.toString();
  }

  private String picture(Map<String, Object> block, long width) {
    Map<String, Object> image = HtmlText.object(block.get("image"));
    double inches = Math.min(OfficeText.number(block.get("mm"), "the width of a picture") / OfficeText.MILLIMETRES_PER_INCH, WordText.inches(width));
    double pixels = inches * OfficeText.PIXELS_PER_INCH;
    double height = pixels * OfficeText.number(image.get("height"), "the height of a picture") / OfficeText.number(image.get("width"), "the width of a picture");
    if (height * OfficeText.UNITS_PER_PIXEL > Integer.MAX_VALUE) throw new IllegalArgumentException("a picture is higher than Word can show; give it a smaller width");
    String size = "cx=\"" + Math.round(pixels * OfficeText.UNITS_PER_PIXEL) + "\" cy=\"" + Math.round(height * OfficeText.UNITS_PER_PIXEL) + "\"";
    String link = links.add("image", draft.file.picture(image));
    draft.pictures++;
    String drawing = "<w:r><w:drawing><wp:inline distT=\"0\" distB=\"0\" distL=\"0\" distR=\"0\"><wp:extent " + size + "/><wp:effectExtent t=\"0\" r=\"0\" b=\"0\" l=\"0\"/>"
        + "<wp:docPr id=\"" + draft.pictures + "\" name=\"\"/><wp:cNvGraphicFramePr><a:graphicFrameLocks xmlns:a=\"" + DRAWING + "\" noChangeAspect=\"1\"/></wp:cNvGraphicFramePr>"
        + "<a:graphic xmlns:a=\"" + DRAWING + "\"><a:graphicData uri=\"" + PICTURE + "\"><pic:pic xmlns:pic=\"" + PICTURE + "\">"
        + "<pic:nvPicPr><pic:cNvPr id=\"0\" name=\"\" descr=\"\"/><pic:cNvPicPr><a:picLocks noChangeAspect=\"1\" noChangeArrowheads=\"1\"/></pic:cNvPicPr></pic:nvPicPr>"
        + "<pic:blipFill><a:blip r:embed=\"" + link + "\" cstate=\"none\"/><a:srcRect/><a:stretch><a:fillRect/></a:stretch></pic:blipFill>"
        + "<pic:spPr bwMode=\"auto\"><a:xfrm><a:off x=\"0\" y=\"0\"/><a:ext " + size + "/></a:xfrm><a:prstGeom prst=\"rect\"><a:avLst/></a:prstGeom></pic:spPr>"
        + "</pic:pic></a:graphicData></a:graphic></wp:inline></w:drawing></w:r>";
    return WordText.paragraph(spaceAfter() + alignment(block), drawing);
  }

  /** Blocks side by side are a table without lines; the gap between two is the right margin of a cell. */
  private String sideBySide(Map<String, Object> block, long width) {
    List<Map<String, Object>> cells = HtmlText.list(block.get("cells")).stream().map(HtmlText::object).toList();
    if (cells.isEmpty()) return "";
    long gap = WordText.twips(Measures.GAP);
    int last = cells.size() - 1;
    long[] inner = cells.stream().mapToLong(cell -> (long) Math.floor((width - gap * last) * OfficeText.number(cell.get("share"), "the share of a cell of a row"))).toArray();
    for (long room : inner) {
      if (room <= 0) {
        throw new IllegalArgumentException(cells.size() + " blocks side by side leave no room for one of them in Word; give it a larger share or set fewer side by side");
      }
    }
    long[] sizes = new long[inner.length];
    StringBuilder written = new StringBuilder();
    for (int index = 0; index <= last; index++) {
      long right = index < last ? gap : 0;
      sizes[index] = inner[index] + right;
      String blocks = of(cells.get(index).get("blocks"), inner[index]);
      written.append(WordGrid.cellOfBlocks(blocks.isEmpty() ? WordText.gap(THIN_GAP) : blocks, sizes[index], right));
    }
    return WordGrid.table(sizes, WordGrid.rowOfBlocks(written.toString()), false) + WordText.gap(THIN_GAP);
  }
}
