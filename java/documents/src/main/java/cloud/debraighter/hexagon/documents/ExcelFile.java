package cloud.debraighter.hexagon.documents;

import cloud.debraighter.hexagon.documents.ExcelColumns.Span;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * The model of a document as a file of Excel: numbers and days as values, formulas that Excel computes, and one sheet
 * per heading of level 1. What it holds is what node/documents-office writes, cell for cell; office-cases.json of
 * conformance/documents holds the two equal.
 */
public final class ExcelFile {
  static final String MAIN = "http://schemas.openxmlformats.org/spreadsheetml/2006/main";
  private static final String NAMESPACES = " xmlns=\"" + MAIN + "\" xmlns:r=\"" + OfficeFile.RELATIONSHIPS + "\"";
  /** The height of a row in the newer form of the format, which an older program leaves out. */
  private static final String NEWER = " xmlns:mc=\"http://schemas.openxmlformats.org/markup-compatibility/2006\" mc:Ignorable=\"x14ac\""
      + " xmlns:x14ac=\"http://schemas.microsoft.com/office/spreadsheetml/2009/9/ac\"";
  private static final int LONGEST_NAME = 31;
  /** A name that Excel keeps for itself. */
  private static final String KEPT_NAME = "history";
  private static final String NAME_WITHOUT_SIGNS = "Document";
  private static final Pattern FORBIDDEN_SIGNS = Pattern.compile("[\\[\\]:*?/\\\\]");
  /** The attribute by which Excel names the paper A4. Letter is the paper it takes where none is named. */
  private static final Map<String, String> PAPER = Map.of("A4", " paperSize=\"9\"", "LETTER", "");

  private final Map<String, Object> model;
  private final Map<String, Object> theme;
  private final OfficeFile file = new OfficeFile("xl");
  private final ExcelStyles styles = new ExcelStyles();

  private ExcelFile(Map<String, Object> model) {
    this.model = model;
    this.theme = HtmlText.object(model.get("theme"));
  }

  /**
   * The file of a model, as {@link Documents#model} answers it and schema/document-model.schema.json describes it.
   *
   * @throws IllegalArgumentException with the value that no file of Excel can hold, such as a text of more than 32767 signs
   */
  public static byte[] of(Map<String, Object> model) {
    Values.refuseTooDeep(model, "the model of a document", HtmlPage.MOST_NESTED);
    return new ExcelFile(model).bytes();
  }

  private byte[] bytes() {
    HtmlText.hexColor(theme.get("color")); // a colour that no file takes is refused, also where no block shows it
    List<List<Map<String, Object>>> sheets = sheets();
    List<String> names = names(sheets);
    OfficeFile.Links links = new OfficeFile.Links();
    StringBuilder entries = new StringBuilder();
    StringBuilder repeated = new StringBuilder();
    for (int index = 0; index < sheets.size(); index++) {
      ExcelSheet sheet = writeSheet(sheets.get(index), index + 1);
      String name = OfficeText.markup(names.get(index));
      String link = links.add("worksheet", "worksheets/sheet" + (index + 1) + ".xml");
      entries.append("<sheet name=\"").append(name).append("\" sheetId=\"").append(index + 1).append("\" r:id=\"").append(link).append("\"/>");
      if (sheet.repeatedRow > 0) {
        repeated.append("<definedName name=\"_xlnm.Print_Titles\" localSheetId=\"").append(index).append("\">&apos;").append(name).append("&apos;!$").append(sheet.repeatedRow)
            .append(":$").append(sheet.repeatedRow).append("</definedName>");
      }
    }
    links.add("styles", "styles.xml");
    file.part("styles.xml", "spreadsheetml.styles", styles.xml());
    if (styles.holdsTexts()) {
      links.add("sharedStrings", "sharedStrings.xml");
      file.part("sharedStrings.xml", "spreadsheetml.sharedStrings", styles.textsXml());
    }
    // Excel computes every formula when it opens the file, so no stored result can be stale.
    file.part("workbook.xml", "spreadsheetml.sheet.main", "<workbook" + NAMESPACES + "><sheets>" + entries + "</sheets>"
        + (repeated.isEmpty() ? "" : "<definedNames>" + repeated + "</definedNames>") + "<calcPr calcId=\"171027\" fullCalcOnLoad=\"1\"/></workbook>");
    file.links("workbook.xml", links);
    return file.bytes("workbook.xml", model.get("title"));
  }

  private ExcelSheet writeSheet(List<Map<String, Object>> blocks, int number) {
    ExcelSheet sheet = new ExcelSheet(theme, ExcelColumns.widths(blocks, theme), blocks.stream().filter(block -> "table".equals(block.get("kind"))).count());
    ExcelPictures pictures = new ExcelPictures(sheet, file);
    ExcelBlocks drawing = new ExcelBlocks(sheet, pictures);
    blocks.forEach(block -> drawing.draw(block, new Span(1, sheet.widths.length)));
    OfficeFile.Links links = new OfficeFile.Links();
    String name = "worksheets/sheet" + number + ".xml";
    file.part(name, "spreadsheetml.worksheet", "<worksheet" + NAMESPACES + NEWER + "><sheetPr><pageSetUpPr fitToPage=\"1\"/></sheetPr><dimension ref=\"" + sheet.dimension()
        + "\"/><sheetViews><sheetView workbookViewId=\"0\" showGridLines=\"0\"/></sheetViews>"
        + "<sheetFormatPr defaultRowHeight=\"15\" outlineLevelRow=\"0\" outlineLevelCol=\"0\" x14ac:dyDescent=\"55\"/>" + sheet.columnsXml() + sheet.cellsXml(styles) + page()
        + bands() + sheet.breaksXml() + pictures.reference(number, links) + "</worksheet>");
    file.links(name, links);
    return sheet;
  }

  private static String inches(double millimetres) {
    return Values.text(millimetres / OfficeText.MILLIMETRES_PER_INCH);
  }

  /** A sheet prints as wide as one page and as long as it needs. */
  private String page() {
    Map<String, Object> page = HtmlText.object(model.get("page"));
    Map<String, Object> margin = HtmlText.object(page.get("margin"));
    double top = OfficeText.number(margin.get("top"), "a margin of the page");
    double bottom = OfficeText.number(margin.get("bottom"), "a margin of the page");
    return "<pageMargins left=\"" + inches(OfficeText.number(margin.get("left"), "a margin of the page")) + "\" right=\"" + inches(OfficeText.number(margin.get("right"), "a margin of the page"))
        + "\" top=\"" + inches(top) + "\" bottom=\"" + inches(bottom) + "\" header=\"" + inches(OfficeText.bandMargin(top)) + "\" footer=\"" + inches(OfficeText.bandMargin(bottom)) + "\"/>"
        + "<pageSetup" + HtmlText.chosen(PAPER, page.get("size"), "the size of the page") + " orientation=\"" + (Boolean.TRUE.equals(page.get("landscape")) ? "landscape" : "portrait")
        + "\" horizontalDpi=\"4294967295\" verticalDpi=\"4294967295\" scale=\"100\" fitToWidth=\"1\" fitToHeight=\"0\"/>";
  }

  private String band(String tag, String band, String pages) {
    String text = ExcelBands.of(HtmlText.object(model.get(band)).get(pages), theme);
    return text.isEmpty() ? "" : "<" + tag + ">" + OfficeText.markup(text) + "</" + tag + ">";
  }

  private String bands() {
    String ofFirst = band("firstHeader", "header", "first") + band("firstFooter", "footer", "first");
    String bands = band("oddHeader", "header", "rest") + band("oddFooter", "footer", "rest") + ofFirst;
    return "<headerFooter differentFirst=\"1\"" + (bands.isEmpty() ? "/>" : ">" + bands + "</headerFooter>");
  }

  private static boolean isMainHeading(Map<String, Object> block) {
    return "heading".equals(block.get("kind")) && OfficeText.level(block) == 1;
  }

  /** The blocks of each sheet: a heading of level 1 starts a sheet, once its sheet holds one. */
  private List<List<Map<String, Object>>> sheets() {
    List<List<Map<String, Object>>> sheets = new ArrayList<>(List.of(new ArrayList<>()));
    for (Map<String, Object> block : ExcelColumns.objects(model.get("blocks"))) {
      if (isMainHeading(block) && sheets.getLast().stream().anyMatch(ExcelFile::isMainHeading)) sheets.add(new ArrayList<>());
      sheets.getLast().add(block);
    }
    return sheets;
  }

  /** The names of the sheets, in their order. Excel tells no two names apart by their case. */
  private List<String> names(List<List<Map<String, Object>>> sheets) {
    Set<String> used = new HashSet<>(Set.of(KEPT_NAME));
    List<String> names = new ArrayList<>();
    for (List<Map<String, Object>> blocks : sheets) {
      String base = baseName(blocks);
      String name = shortName(base, "");
      for (int number = 2; !used.add(name.toLowerCase(Locale.ROOT)); number++) name = shortName(base, " " + number);
      names.add(name);
    }
    return names;
  }

  private String baseName(List<Map<String, Object>> blocks) {
    String text = blocks.stream().filter(ExcelFile::isMainHeading).findFirst().map(head -> OfficeText.plain(HtmlText.list(head.get("runs")))).orElseGet(() -> HtmlText.text(model.get("title")));
    // An apostrophe breaks the reference of a head that repeats on each page.
    String base = Values.trimmed(FORBIDDEN_SIGNS.matcher(text).replaceAll(" ").replace("'", "’"));
    return base.isEmpty() ? NAME_WITHOUT_SIGNS : base;
  }

  /** Whole characters only, so that no sign of two code units is cut in two. */
  private static String shortName(String base, String end) {
    StringBuilder kept = new StringBuilder();
    for (int sign : base.codePoints().toArray()) {
      if (kept.length() + Character.charCount(sign) + end.length() > LONGEST_NAME) break;
      kept.appendCodePoint(sign);
    }
    return Values.trimmedEnd(kept.toString()) + end;
  }
}
