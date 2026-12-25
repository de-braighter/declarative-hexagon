package cloud.debraighter.hexagon.documents;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * The sheet of a page: the paper that a browser prints it on, and the look of each block. Every value of a theme that
 * stands here is checked against a closed form, or quoted sign by sign.
 */
final class HtmlSheet {
  /** Width and height of a paper in millimetres, upright. */
  private record Paper(String name, double width, double height) {}

  private static final Map<String, Paper> PAPERS = papers();
  private static final List<String> SIDES = List.of("top", "right", "bottom", "left");
  private static final int DEEPEST_HEADING = 6;

  private HtmlSheet() {}

  private static Map<String, Paper> papers() {
    Map<String, Paper> papers = new LinkedHashMap<>();
    papers.put("A4", new Paper("A4", 210, 297));
    papers.put("LETTER", new Paper("letter", 215.9, 279.4));
    return papers;
  }

  /** The paper for print, and on a screen a column as wide as the paper with its margins as padding. */
  private static String pageRules(Map<String, Object> page) {
    Paper paper = HtmlText.chosen(PAPERS, page.get("size"), "the size of the page");
    boolean landscape = Boolean.TRUE.equals(page.get("landscape"));
    Map<String, Object> margin = HtmlText.object(page.get("margin"));
    String margins = SIDES.stream().map(side -> HtmlText.length(margin.get(side), "mm", "the " + side + " margin of the page")).collect(Collectors.joining(" "));
    String width = HtmlText.length(landscape ? paper.height() : paper.width(), "mm", "the width of the paper");
    return String.join("\n",
        "@page{size:" + paper.name() + " " + (landscape ? "landscape" : "portrait") + ";margin:" + margins + "}",
        "body{box-sizing:border-box;max-width:" + width + ";margin:0 auto;padding:" + margins + "}",
        "@media print{body{max-width:none;padding:0}}");
  }

  private static String headingRules() {
    return IntStream.rangeClosed(1, DEEPEST_HEADING).mapToObj(level -> "h" + level + "{font-size:" + Measures.headingPercent(level) + "%}").collect(Collectors.joining());
  }

  private static String blockRules(Map<String, Object> theme) {
    String color = HtmlText.hexColor(theme.get("color"));
    String font = HtmlText.length(theme.get("size"), "pt", "the size of the theme") + "/1.3 " + HtmlText.sheet(theme.get("font")) + ",sans-serif";
    return String.join("\n",
        "body{font:" + font + ";color:black;background:white;print-color-adjust:exact}",
        "h1,h2,h3,h4,h5,h6{color:#" + color + ";margin:10pt 0 6pt;break-after:avoid;overflow-wrap:anywhere}",
        headingRules(),
        // A line break of a text stays one; between two elements it would open an empty line.
        "h1,h2,h3,h4,h5,h6,p,li,th,td{white-space:pre-line}",
        "p{margin:0 0 8pt;overflow-wrap:anywhere}li{overflow-wrap:anywhere}img{height:auto;max-width:100%}",
        ".is-left{text-align:left}.is-center{text-align:center}.is-right{text-align:right}",
        ".row{display:flex;gap:" + Measures.GAP + "mm}.row>div{min-width:0}.page-break{break-after:page}",
        ".band{font-size:" + Measures.SMALL_SIZE + "pt;color:#" + Measures.SMALL_COLOR + "}",
        "header.band{margin-bottom:12pt}footer.band{margin-top:12pt}",
        "table{border-collapse:collapse;margin:2pt 0 12pt}th,td{padding:4pt;text-align:left;vertical-align:top}",
        ".fields th{font-weight:normal;color:#" + Measures.LABEL_COLOR + "}",
        // A word longer than its column breaks, so that no column leaves the page; a number stays whole.
        ".fields th,.fields td,.data th,.data td{overflow-wrap:anywhere}",
        ".data{width:100%}.data tr{border-bottom:.5pt solid #" + Measures.RULE_COLOR + ";break-inside:avoid}",
        ".data thead th{background:#" + color + ";color:#" + Measures.WHITE + ";font-weight:bold}",
        ".data .is-numeric{text-align:right;white-space:nowrap;overflow-wrap:normal}",
        ".data tfoot td{font-weight:bold;border-top:1pt solid #" + color + "}");
  }

  /** The whole sheet of a document. */
  static String of(Map<String, Object> model) {
    return pageRules(HtmlText.object(model.get("page"))) + "\n" + blockRules(HtmlText.object(model.get("theme")));
  }
}
