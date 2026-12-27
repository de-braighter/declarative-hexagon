package cloud.debraighter.hexagon.documents;

import java.util.List;
import java.util.Map;

/**
 * The model of a document as a file of Word, with heading styles, lists, a head of a table that repeats on each page,
 * and page fields. What it shows is what node/documents-office shows, element for element; office-cases.json of
 * conformance/documents holds the two equal.
 */
public final class WordFile {
  private static final String NAMESPACES = " xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\" xmlns:r=\"" + OfficeFile.RELATIONSHIPS
      + "\" xmlns:wp=\"http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing\"";
  /** Twips of the short and the long side of a sheet of paper. */
  private static final Map<String, long[]> PAPER = Map.of("A4", new long[] {11906, 16838}, "LETTER", new long[] {12240, 15840});
  private static final int HEADINGS = 3;
  private static final double PERCENT = 100;

  private WordFile() {}

  /**
   * The file of a model, as {@link Documents#model} answers it and schema/document-model.schema.json describes it.
   *
   * @throws IllegalArgumentException with the value that no file of Word can hold
   */
  public static byte[] of(Map<String, Object> model) {
    Values.refuseTooDeep(model, "the model of a document", HtmlPage.MOST_NESTED);
    Map<String, Object> theme = HtmlText.object(model.get("theme"));
    Page page = Page.of(HtmlText.object(model.get("page")));
    OfficeFile file = new OfficeFile("word");
    WordBlocks.Draft draft = new WordBlocks.Draft(file, theme);
    OfficeFile.Links links = new OfficeFile.Links();
    String bands = band(draft, links, "header", HtmlText.object(model.get("header")), page) + band(draft, links, "footer", HtmlText.object(model.get("footer")), page);
    String body = new WordBlocks(draft, links, false).of(model.get("blocks"), page.innerWidth());
    links.add("styles", "styles.xml");
    links.add("numbering", "numbering.xml");
    links.add("settings", "settings.xml");
    file.part("document.xml", "wordprocessingml.document.main", "<w:document" + NAMESPACES + "><w:body>" + body + "<w:sectPr>" + bands + page.xml() + "</w:sectPr></w:body></w:document>");
    file.part("styles.xml", "wordprocessingml.styles", styles(theme));
    file.part("numbering.xml", "wordprocessingml.numbering", numbering(draft.lists));
    file.part("settings.xml", "wordprocessingml.settings", "<w:settings" + NAMESPACES + "><w:compat><w:compatSetting w:name=\"compatibilityMode\""
        + " w:uri=\"http://schemas.microsoft.com/office/word\" w:val=\"15\"/></w:compat></w:settings>");
    file.links("document.xml", links);
    return file.bytes("document.xml", model.get("title"));
  }

  /** The references to the header or the footer of the first page and of every other one, each a part of its own. */
  private static String band(WordBlocks.Draft draft, OfficeFile.Links links, String kind, Map<String, Object> band, Page page) {
    String first = bandPart(draft, links, kind + "2.xml", kind, band.get("first"), page);
    String rest = bandPart(draft, links, kind + "1.xml", kind, band.get("rest"), page);
    return "<w:" + kind + "Reference w:type=\"default\" r:id=\"" + rest + "\"/><w:" + kind + "Reference w:type=\"first\" r:id=\"" + first + "\"/>";
  }

  /** A band that writes nothing still needs a paragraph, or Word calls the file damaged. */
  private static String bandPart(WordBlocks.Draft draft, OfficeFile.Links links, String name, String kind, Object blocks, Page page) {
    OfficeFile.Links own = new OfficeFile.Links();
    String written = new WordBlocks(draft, own, true).of(blocks, page.innerWidth());
    String tag = kind.equals("header") ? "w:hdr" : "w:ftr";
    draft.file.part(name, "wordprocessingml." + kind, "<" + tag + NAMESPACES + ">" + (written.isEmpty() ? WordText.paragraph("", "") : written) + "</" + tag + ">");
    draft.file.links(name, own);
    return links.add(kind, name);
  }

  /** The page in twips. */
  private record Page(long width, long height, boolean landscape, long top, long right, long bottom, long left, long header, long footer) {

    static Page of(Map<String, Object> page) {
      long[] paper = HtmlText.chosen(PAPER, page.get("size"), "the size of the page");
      boolean landscape = Boolean.TRUE.equals(page.get("landscape"));
      Map<String, Object> margin = HtmlText.object(page.get("margin"));
      return new Page(paper[landscape ? 1 : 0], paper[landscape ? 0 : 1], landscape, twips(margin, "top", 1), twips(margin, "right", 1), twips(margin, "bottom", 1),
          twips(margin, "left", 1), twips(margin, "top", 2), twips(margin, "bottom", 2));
    }

    private static long twips(Map<String, Object> margin, String side, int part) {
      return WordText.twips(OfficeText.number(margin.get(side), "a margin of the page") / part);
    }

    /** The width between the margins. */
    long innerWidth() {
      return width - left - right;
    }

    String xml() {
      return "<w:pgSz w:w=\"" + width + "\" w:h=\"" + height + "\" w:orient=\"" + (landscape ? "landscape" : "portrait") + "\"/><w:pgMar w:top=\"" + top + "\" w:right=\"" + right
          + "\" w:bottom=\"" + bottom + "\" w:left=\"" + left + "\" w:header=\"" + header + "\" w:footer=\"" + footer + "\" w:gutter=\"0\"/><w:pgNumType/><w:titlePg/><w:docGrid w:linePitch=\"360\"/>";
    }
  }

  private static String styles(Map<String, Object> theme) {
    String font = OfficeText.markup(HtmlText.text(theme.get("font")));
    String fonts = "<w:rFonts w:ascii=\"" + font + "\" w:cs=\"" + font + "\" w:eastAsia=\"" + font + "\" w:hAnsi=\"" + font + "\"/>";
    double size = OfficeText.number(theme.get("size"), "the size of the theme") * WordText.HALF_POINTS;
    StringBuilder headings = new StringBuilder();
    for (int level = 1; level <= HEADINGS; level++) {
      long own = Math.round(size * (Measures.headingPercent(level) / PERCENT));
      headings.append("<w:style w:type=\"paragraph\" w:styleId=\"Heading").append(level).append("\"><w:name w:val=\"Heading ").append(level)
          .append("\"/><w:basedOn w:val=\"Normal\"/><w:next w:val=\"Normal\"/><w:qFormat/><w:pPr><w:keepNext/><w:spacing w:after=\"120\" w:before=\"200\"/></w:pPr><w:rPr>")
          .append(fonts).append("<w:b/><w:bCs/><w:color w:val=\"").append(HtmlText.hexColor(theme.get("color"))).append("\"/>").append(WordText.size(own)).append("</w:rPr></w:style>");
    }
    String text = Values.text(size);
    return "<w:styles" + NAMESPACES + "><w:docDefaults><w:rPrDefault><w:rPr>" + fonts + "<w:sz w:val=\"" + text + "\"/><w:szCs w:val=\"" + text
        + "\"/></w:rPr></w:rPrDefault><w:pPrDefault/></w:docDefaults>"
        + "<w:style w:type=\"paragraph\" w:styleId=\"Normal\" w:default=\"1\"><w:name w:val=\"Normal\"/><w:qFormat/></w:style>"
        + "<w:style w:type=\"table\" w:styleId=\"TableNormal\" w:default=\"1\"><w:name w:val=\"Normal Table\"/><w:tblPr><w:tblInd w:type=\"dxa\" w:w=\"0\"/><w:tblCellMar>"
        + "<w:top w:type=\"dxa\" w:w=\"0\"/><w:left w:type=\"dxa\" w:w=\"108\"/><w:bottom w:type=\"dxa\" w:w=\"0\"/><w:right w:type=\"dxa\" w:w=\"108\"/></w:tblCellMar></w:tblPr></w:style>"
        + headings
        + "<w:style w:type=\"paragraph\" w:styleId=\"ListParagraph\"><w:name w:val=\"List Paragraph\"/><w:basedOn w:val=\"Normal\"/><w:qFormat/></w:style></w:styles>";
  }

  private static String listKind(int number, String format, String mark) {
    return "<w:abstractNum w:abstractNumId=\"" + number + "\"><w:multiLevelType w:val=\"hybridMultilevel\"/><w:lvl w:ilvl=\"0\"><w:start w:val=\"1\"/><w:numFmt w:val=\"" + format
        + "\"/><w:lvlText w:val=\"" + mark + "\"/><w:lvlJc w:val=\"left\"/><w:pPr><w:ind w:left=\"360\" w:hanging=\"260\"/></w:pPr></w:lvl></w:abstractNum>";
  }

  /** Each list starts at 1 again, so it takes a number of its own. */
  private static String numbering(List<Integer> lists) {
    StringBuilder numbers = new StringBuilder(listKind(WordBlocks.LIST_OF_POINTS, "bullet", "•") + listKind(WordBlocks.LIST_OF_NUMBERS, "decimal", "%1."));
    for (int index = 0; index < lists.size(); index++) {
      numbers.append("<w:num w:numId=\"").append(index + 1).append("\"><w:abstractNumId w:val=\"").append(lists.get(index))
          .append("\"/><w:lvlOverride w:ilvl=\"0\"><w:startOverride w:val=\"1\"/></w:lvlOverride></w:num>");
    }
    return "<w:numbering" + NAMESPACES + ">" + numbers + "</w:numbering>";
  }
}
