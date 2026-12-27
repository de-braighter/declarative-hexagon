package cloud.debraighter.hexagon.documents;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The looks of the cells of a file of Excel, each stored once, and the texts of the cells, each stored once too. */
final class ExcelStyles {
  private static final int FIRST_OWN_FORMAT = 164;
  /** The formats that Excel knows by a number. */
  private static final Map<String, Integer> KNOWN_FORMATS = Map.of("#,##0", 3, "#,##0.00", 4, "mm-dd-yy", 14, "@", 49);

  /** The look of a cell. Merged cells share one, so a change shows in all of them. Each member is null where the look says nothing. */
  static final class Look {
    String format;
    String font;
    String fill;
    String border;
    String alignment;
  }

  /** The font of a text. @param color six hexadecimal digits, or null */
  record Font(boolean bold, boolean italic, String color, double size, String name) {
    String xml(String tag, String nameTag) {
      return "<" + tag + ">" + (bold ? "<b/>" : "") + (italic ? "<i/>" : "") + (color == null ? "" : "<color rgb=\"FF" + color + "\"/>")
          + "<sz val=\"" + Values.text(size) + "\"/><" + nameTag + " val=\"" + OfficeText.markup(name) + "\"/></" + tag + ">";
    }
  }

  /** Things of one kind, each stored once under a number that counts from 0. */
  private static final class Numbered {
    private final Map<String, Integer> numbersByXml = new LinkedHashMap<>();

    Numbered(String... first) {
      for (String xml : first) numberOf(xml);
    }

    int numberOf(String xml) {
      return numbersByXml.computeIfAbsent(xml, unknown -> numbersByXml.size());
    }

    String xml(String tag) {
      return "<" + tag + " count=\"" + numbersByXml.size() + "\">" + String.join("", numbersByXml.keySet()) + "</" + tag + ">";
    }
  }

  private final Map<String, Integer> ownFormats = new LinkedHashMap<>();
  private final Numbered fonts = new Numbered("<font><color theme=\"1\"/><family val=\"2\"/><scheme val=\"minor\"/><sz val=\"11\"/><name val=\"Calibri\"/></font>");
  private final Numbered fills = new Numbered("<fill><patternFill patternType=\"none\"/></fill>", "<fill><patternFill patternType=\"gray125\"/></fill>");
  private final Numbered borders = new Numbered(border("", ""));
  private final Numbered looks = new Numbered("<xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\" xfId=\"0\"/>");
  private final Numbered texts = new Numbered();
  private int usedTexts;

  /** @param top the look of the line above, or nothing @param bottom the look of the line below, or nothing */
  private static String border(String top, String bottom) {
    return "<border><left/><right/>" + top + (top.isEmpty() ? "<top/>" : "") + bottom + (bottom.isEmpty() ? "<bottom/>" : "") + "<diagonal/></border>";
  }

  static String lineAbove(String color) {
    return border("<top style=\"medium\"><color rgb=\"FF" + color + "\"/></top>", "");
  }

  static String lineBelow(String color) {
    return border("", "<bottom style=\"thin\"><color rgb=\"FF" + color + "\"/></bottom>");
  }

  static String fill(String color) {
    return "<fill><patternFill patternType=\"solid\"><fgColor rgb=\"FF" + color + "\"/></patternFill></fill>";
  }

  static String alignment(String horizontal, boolean isAtTop, boolean wraps) {
    return "<alignment horizontal=\"" + horizontal + "\"" + (isAtTop ? " vertical=\"top\"" : "") + (wraps ? " wrapText=\"1\"" : "") + "/>";
  }

  private int formatNumber(String format) {
    if (format == null) return 0;
    Integer known = KNOWN_FORMATS.get(format);
    return known != null ? known : ownFormats.computeIfAbsent(format, unknown -> FIRST_OWN_FORMAT + ownFormats.size());
  }

  private static String applied(int number, String what) {
    return number == 0 ? "" : " apply" + what + "=\"1\"";
  }

  /** The number of a look, which a cell names. */
  int numberOf(Look look) {
    int format = formatNumber(look.format);
    int font = look.font == null ? 0 : fonts.numberOf(look.font);
    int border = look.border == null ? 0 : borders.numberOf(look.border);
    int fill = look.fill == null ? 0 : fills.numberOf(look.fill);
    String start = "<xf numFmtId=\"" + format + "\" fontId=\"" + font + "\" fillId=\"" + fill + "\" borderId=\"" + border + "\" xfId=\"0\""
        + applied(format, "NumberFormat") + applied(font, "Font") + applied(fill, "Fill") + applied(border, "Border");
    return looks.numberOf(look.alignment == null ? start + "/>" : start + " applyAlignment=\"1\">" + look.alignment + "</xf>");
  }

  /** The number of a text, which a cell names. @param xml the text as {@link #text} or {@link #run} writes it */
  int numberOfText(String xml) {
    usedTexts++;
    return texts.numberOf("<si>" + xml + "</si>");
  }

  /** A program that reads XML leaves out white space at an end of a text unless it is told to keep it. */
  static String text(String text) {
    boolean keepsSpace = text.indexOf('\n') >= 0 || !Values.trimmed(text).equals(text);
    return "<t" + (keepsSpace ? " xml:space=\"preserve\"" : "") + ">" + OfficeText.markup(text) + "</t>";
  }

  static String run(String text, Font font) {
    return "<r>" + font.xml("rPr", "rFont") + text(text) + "</r>";
  }

  boolean holdsTexts() {
    return usedTexts > 0;
  }

  String textsXml() {
    return "<sst xmlns=\"" + ExcelFile.MAIN + "\" count=\"" + usedTexts + "\" uniqueCount=\"" + texts.numbersByXml.size() + "\">" + String.join("", texts.numbersByXml.keySet()) + "</sst>";
  }

  String xml() {
    List<String> formats = new ArrayList<>();
    ownFormats.forEach((format, number) -> formats.add("<numFmt numFmtId=\"" + number + "\" formatCode=\"" + OfficeText.markup(format) + "\"/>"));
    return "<styleSheet xmlns=\"" + ExcelFile.MAIN + "\">" + (formats.isEmpty() ? "" : "<numFmts count=\"" + formats.size() + "\">" + String.join("", formats) + "</numFmts>")
        + fonts.xml("fonts") + fills.xml("fills") + borders.xml("borders") + "<cellStyleXfs count=\"1\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\"/></cellStyleXfs>"
        + looks.xml("cellXfs") + "<cellStyles count=\"1\"><cellStyle name=\"Normal\" xfId=\"0\" builtinId=\"0\"/></cellStyles></styleSheet>";
  }
}
