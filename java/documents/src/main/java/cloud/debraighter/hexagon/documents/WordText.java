package cloud.debraighter.hexagon.documents;

import java.util.Map;
import java.util.stream.Collectors;

/** The text of a paragraph of Word. */
final class WordText {
  private static final int TWIPS_PER_INCH = 1440;
  private static final double TWIPS_PER_MILLIMETRE = TWIPS_PER_INCH / OfficeText.MILLIMETRES_PER_INCH;
  /** Word counts the size of a font in half points. */
  static final int HALF_POINTS = 2;
  static final Look PLAIN = new Look(null, null, null, 0);
  /** The look of a header and a footer. */
  static final Look SMALL = new Look(null, null, Measures.SMALL_COLOR, Measures.SMALL_SIZE * HALF_POINTS);
  private static final Map<String, String> PAGE_FIELDS = Map.of("current", "PAGE", "total", "NUMPAGES");

  private WordText() {}

  /** The look of a run; what is null, or a size of 0, is as the style says. The size is in half points. */
  record Look(Boolean bold, Boolean italic, String color, int size) {
    static Look bold(String color) {
      return new Look(true, null, color, 0);
    }

    static Look colored(String color) {
      return new Look(null, null, color, 0);
    }

    private Look with(Map<String, Object> run) {
      return new Look(run.get("bold") instanceof Boolean given ? given : bold, run.get("italic") instanceof Boolean given ? given : italic, color, size);
    }

    String xml() {
      String xml = flag("b", bold) + flag("i", italic) + (color == null ? "" : "<w:color w:val=\"" + color + "\"/>") + (size == 0 ? "" : WordText.size(size));
      return xml.isEmpty() ? "" : "<w:rPr>" + xml + "</w:rPr>";
    }

    /** Word keeps the look of a complex script, such as Arabic, in an element of its own. */
    private static String flag(String name, Boolean given) {
      if (given == null) return "";
      String value = given ? "/>" : " w:val=\"false\"/>";
      return "<w:" + name + value + "<w:" + name + "Cs" + value;
    }
  }

  static String size(long halfPoints) {
    return "<w:sz w:val=\"" + halfPoints + "\"/><w:szCs w:val=\"" + halfPoints + "\"/>";
  }

  /** Word measures a page in twips, the twentieth of a point. */
  static long twips(double millimetres) {
    return Math.round(millimetres * TWIPS_PER_MILLIMETRE);
  }

  static double inches(double twips) {
    return twips / TWIPS_PER_INCH;
  }

  /** One run per line, since Word breaks a line by a mark of its own, not by a sign. */
  static String text(String text, Look look) {
    StringBuilder runs = new StringBuilder();
    String[] lines = text.split("\n", -1);
    for (int index = 0; index < lines.length; index++) {
      runs.append(run(look, (index > 0 ? "<w:br/>" : "") + "<w:t xml:space=\"preserve\">" + OfficeText.markup(lines[index]) + "</w:t>"));
    }
    return runs.toString();
  }

  private static String run(Look look, String content) {
    return "<w:r>" + look.xml() + content + "</w:r>";
  }

  private static String pageField(Object mark, Look look) {
    String field = HtmlText.chosen(PAGE_FIELDS, mark, "the page of a run");
    return run(look, "<w:fldChar w:fldCharType=\"begin\"/>") + run(look, "<w:instrText xml:space=\"preserve\">" + field + "</w:instrText>")
        + run(look, "<w:fldChar w:fldCharType=\"separate\"/>") + run(look, "<w:fldChar w:fldCharType=\"end\"/>");
  }

  static String runs(Object runs, Look look) {
    return HtmlText.list(runs).stream().map(HtmlText::object)
        .map(run -> run.get("page") != null ? pageField(run.get("page"), look.with(run)) : text(HtmlText.text(run.get("text")), look.with(run)))
        .collect(Collectors.joining());
  }

  /** @param properties what stands between the start of the paragraph and its text, or nothing */
  static String paragraph(String properties, String runs) {
    String content = (properties.isEmpty() ? "" : "<w:pPr>" + properties + "</w:pPr>") + runs;
    return content.isEmpty() ? "<w:p/>" : "<w:p>" + content + "</w:p>";
  }

  /** Word asks for a paragraph after every table; its exact height is the gap. */
  static String gap(int twips) {
    return paragraph("<w:spacing w:after=\"0\" w:before=\"0\" w:line=\"" + twips + "\" w:lineRule=\"exact\"/>", "");
  }
}
