package cloud.debraighter.hexagon.documents;

import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** The blocks of a document as the elements of a page. */
final class HtmlBlocks {
  /** A page of HTML is one page, so each page field of a header or a footer reads 1. */
  private static final String ONLY_PAGE = "1";
  private static final int DEEPEST_HEADING = 6;
  /** The share of a cell of a row as a whole number, which every runtime writes alike. */
  private static final int SHARE_PARTS = 10_000;
  private static final Map<String, String> MEDIA_TYPES = table("png", "image/png", "jpg", "image/jpeg");
  private static final Map<String, String> ALIGN_CLASSES =
      table("left", " class=\"is-left\"", "center", " class=\"is-center\"", "right", " class=\"is-right\"");

  private HtmlBlocks() {}

  /** A closed table in the order it is written in, which a refusal names its keys in. */
  private static Map<String, String> table(String... pairs) {
    Map<String, String> table = new LinkedHashMap<>();
    for (int index = 0; index < pairs.length; index += 2) table.put(pairs[index], pairs[index + 1]);
    return table;
  }

  private static String run(Object given) {
    Map<String, Object> run = HtmlText.object(given);
    String text = HtmlText.markup(run.containsKey("page") ? ONLY_PAGE : run.get("text"));
    String emphasised = Boolean.TRUE.equals(run.get("italic")) ? "<i>" + text + "</i>" : text;
    return Boolean.TRUE.equals(run.get("bold")) ? "<b>" + emphasised + "</b>" : emphasised;
  }

  private static String runs(Object runs) {
    return HtmlText.list(runs).stream().map(HtmlBlocks::run).collect(Collectors.joining());
  }

  /** The class of an alignment. It comes from a closed table, so no value of a model reaches the page. */
  private static String alignClass(Map<String, Object> block) {
    return !block.containsKey("align") ? "" : HtmlText.chosen(ALIGN_CLASSES, block.get("align"), "the alignment of a block");
  }

  /** The bytes of a picture as the text of base64 that the model holds them in, read and written anew, so no other text passes. */
  private static String bytes(Object data) {
    try {
      return Base64.getEncoder().encodeToString(Base64.getDecoder().decode((String) data));
    } catch (ClassCastException | NullPointerException | IllegalArgumentException refused) {
      throw new IllegalArgumentException("the data of a picture must be its bytes");
    }
  }

  private static String picture(Map<String, Object> block) {
    Map<String, Object> image = HtmlText.object(block.get("image"));
    String mediaType = HtmlText.chosen(MEDIA_TYPES, image.get("type"), "the type of a picture");
    String source = "data:" + mediaType + ";base64," + bytes(image.get("data"));
    String width = HtmlText.length(block.get("mm"), "mm", "the width of a picture");
    return "<p" + alignClass(block) + "><img alt=\"\" src=\"" + source + "\" style=\"width:" + width + "\"></p>";
  }

  private static String heading(Map<String, Object> block) {
    double level = block.get("level") instanceof Number given ? given.doubleValue() : Double.NaN;
    if (!(level >= 1 && level == Math.rint(level)) || Double.isInfinite(level)) {
      throw new IllegalArgumentException("the level of a heading must be a whole number from 1");
    }
    String tag = "h" + (int) Math.min(level, DEEPEST_HEADING);
    return "<" + tag + alignClass(block) + ">" + runs(block.get("runs")) + "</" + tag + ">";
  }

  private static String list(Map<String, Object> block) {
    String tag = Boolean.TRUE.equals(block.get("ordered")) ? "ol" : "ul";
    String items = HtmlText.list(block.get("items")).stream().map(item -> "<li>" + runs(item) + "</li>").collect(Collectors.joining("\n"));
    return "<" + tag + ">\n" + items + "\n</" + tag + ">";
  }

  private static String rowCell(Object given, Map<String, Object> theme) {
    Map<String, Object> cell = HtmlText.object(given);
    double share = cell.get("share") instanceof Number number ? number.doubleValue() : Double.NaN;
    if (!(share >= 0 && share <= 1)) throw new IllegalArgumentException("the share of a cell of a row must be a number from 0 to 1");
    return "<div style=\"flex:" + Math.round(share * SHARE_PARTS) + " 1 0%\">\n" + of(HtmlText.list(cell.get("blocks")), theme) + "\n</div>";
  }

  private static String sideBySide(Map<String, Object> block, Map<String, Object> theme) {
    return "<div class=\"row\">\n" + HtmlText.list(block.get("cells")).stream().map(cell -> rowCell(cell, theme)).collect(Collectors.joining("\n")) + "\n</div>";
  }

  private static String block(Object given, Map<String, Object> theme) {
    Map<String, Object> block = HtmlText.object(given);
    if (!(block.get("kind") instanceof String kind)) throw new IllegalArgumentException("a block of a page must name its kind");
    return switch (kind) {
      case "heading" -> heading(block);
      case "paragraph" -> "<p" + alignClass(block) + ">" + runs(block.get("runs")) + "</p>";
      case "image" -> picture(block);
      case "row" -> sideBySide(block, theme);
      case "list" -> list(block);
      case "fields" -> HtmlTables.fields(block, theme);
      case "table" -> HtmlTables.table(block, theme);
      case "pagebreak" -> "<div class=\"page-break\"></div>";
      default -> throw new IllegalArgumentException("a page knows no block of the kind \"" + kind + "\"");
    };
  }

  static String of(List<Object> blocks, Map<String, Object> theme) {
    return blocks.stream().map(block -> block(block, theme)).collect(Collectors.joining("\n"));
  }
}
