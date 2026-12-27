package cloud.debraighter.hexagon.documents;

import cloud.debraighter.hexagon.documents.ExcelColumns.Span;
import cloud.debraighter.hexagon.documents.ExcelStyles.Font;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Writes one cell of a sheet, and one text across the columns of a span. */
final class ExcelCells {
  /** Excel's own calendar counts from 1900 with a leap day that never was, so an earlier day has no right number there. */
  private static final LocalDate FIRST_RIGHT_DAY = LocalDate.of(1900, 3, 1);
  /** A word, or the white space between two; a word of more than 100 signs is cut. */
  private static final Pattern WORDS = Pattern.compile("[" + Values.SPACE + "]+|[^" + Values.SPACE + "]{1,100}");

  private final ExcelSheet sheet;

  ExcelCells(ExcelSheet sheet) {
    this.sheet = sheet;
  }

  /** A run of a text. @param bold whether it is bold, or null where its place decides */
  record Run(String text, Boolean bold, boolean italic) {
    static Run of(Object given) {
      Map<String, Object> run = HtmlText.object(given);
      return new Run(HtmlText.text(run.get("text")), run.get("bold") instanceof Boolean bold ? bold : null, Boolean.TRUE.equals(run.get("italic")));
    }

    static Run ofText(String text) {
      return new Run(text, null, false);
    }

    Run with(String other) {
      return new Run(other, bold, italic);
    }
  }

  Font font(boolean bold, String color) {
    return font(bold, color, sheet.themeSize());
  }

  Font font(boolean bold, String color, double size) {
    return new Font(bold, false, color, size, HtmlText.text(sheet.theme.get("font")));
  }

  private String numberFormat(String format) {
    return switch (format) {
      case "text" -> "@";
      case "int" -> "#,##0";
      case "number" -> "#,##0.00";
      // A quotation mark ends the text of a format, so one of the currency is written outside of it.
      case "money" -> "\"" + HtmlText.text(sheet.theme.get("currency")).replace("\"", "\"\\\"\"") + "\" #,##0.00";
      case "percent" -> "0.0%";
      case "date" -> "mm-dd-yy"; // the format 14 of Excel, which it shows in the reader's locale
      default -> throw new IllegalArgumentException("Excel knows no format \"" + format + "\"");
    };
  }

  private String formula(OfficeCell cell, int first) {
    StringBuilder formula = new StringBuilder();
    for (Object part : cell.formula()) {
      if (part instanceof String text) formula.append(text);
      else formula.append(sheet.address(first + (int) OfficeText.number(HtmlText.object(part).get("col"), "the column of a formula")));
    }
    return formula.toString();
  }

  /**
   * Writes a cell into a column of the current row. A day that Excel cannot count is written as text.
   *
   * @param first the column that the table of the cell starts in, which a formula counts from
   */
  ExcelSheet.Held put(int column, OfficeCell given, Font font, int first) {
    boolean isEarly = given.value() instanceof LocalDate day && day.isBefore(FIRST_RIGHT_DAY);
    OfficeCell cell = isEarly ? new OfficeCell(new Values.Cell(given.shown(sheet.theme), "text"), given.formula(), false) : given;
    ExcelSheet.Held held = sheet.cell(column);
    Object value = cell.value();
    if (cell.formula() != null) {
      held.formula = formula(cell, first);
      held.value = value;
    } else if (value instanceof String || value instanceof Boolean) {
      held.text = ExcelStyles.text(value instanceof String text ? ExcelSheet.stored(text) : cell.shown(sheet.theme));
    } else {
      held.value = value;
    }
    held.look.format = numberFormat(cell.cell().format());
    held.look.font = font.xml("font", "name");
    held.look.alignment = ExcelStyles.alignment(cell.cell().numeric() ? "right" : "left", true, cell.cell().format().equals("text"));
    return held;
  }

  /** Writes runs across the columns of a span and moves to the next row. A text too tall for one row takes several. */
  void putText(List<Run> runs, Span span, Font font, String align) {
    for (List<Run> piece : pieces(runs, span, font.size())) {
      if (span.to() > span.from()) sheet.merge(span);
      ExcelSheet.Held held = sheet.cell(span.from());
      StringBuilder text = new StringBuilder();
      for (Run run : piece) {
        boolean isBold = run.bold() == null ? font.bold() : run.bold();
        text.append(ExcelStyles.run(ExcelSheet.stored(run.text()), new Font(isBold, run.italic(), font.color(), font.size(), font.name())));
      }
      held.text = text.isEmpty() ? ExcelStyles.text("") : text.toString();
      held.look.alignment = ExcelStyles.alignment(align, true, true);
      sheet.raise(sheet.heightOf(plain(piece), span, font.size()));
      sheet.row++;
    }
  }

  private static String plain(List<Run> runs) {
    StringBuilder text = new StringBuilder();
    runs.forEach(run -> text.append(run.text()));
    return text.toString();
  }

  /** The text of a value in pieces that each fit one row. Only a text can be too tall. */
  List<String> piecesOfValue(OfficeCell cell, Span span) {
    String text = cell.shown(sheet.theme);
    return cell.isText() ? pieces(List.of(Run.ofText(text)), span, sheet.themeSize()).stream().map(ExcelCells::plain).toList() : List.of(text);
  }

  private boolean fits(String text, Span span, double size) {
    return sheet.heightOf(text, span, size) <= ExcelSheet.HIGHEST_ROW;
  }

  /** The runs in pieces that each fit one row; a piece ends behind a word. */
  private List<List<Run>> pieces(List<Run> runs, Span span, double size) {
    if (fits(plain(runs), span, size)) return List.of(runs);
    List<List<Run>> pieces = new ArrayList<>(List.of(new ArrayList<>()));
    StringBuilder text = new StringBuilder(); // what the last piece holds
    for (Run run : runs) {
      boolean continues = false;
      for (String word : words(run.text(), span, size)) {
        // A piece without a word is never closed, or a word that fits no row would be cut off for ever.
        if (!text.isEmpty() && !fits(text + word, span, size)) {
          pieces.add(new ArrayList<>());
          text.setLength(0);
          continues = false;
        }
        text.append(word);
        List<Run> piece = pieces.getLast();
        piece.add(run.with(continues ? piece.removeLast().text() + word : word));
        continues = true;
      }
    }
    return pieces;
  }

  /** The words of a text and the spaces between them; a word too tall for one row on its own is cut into parts of whole signs. */
  private List<String> words(String text, Span span, double size) {
    List<String> words = new ArrayList<>();
    Matcher word = WORDS.matcher(text);
    while (word.find()) {
      if (fits(word.group(), span, size)) words.add(word.group());
      else words.addAll(parts(word.group(), span, size));
    }
    return words;
  }

  private List<String> parts(String word, Span span, double size) {
    List<String> parts = new ArrayList<>();
    StringBuilder part = new StringBuilder();
    for (int sign : word.codePoints().toArray()) {
      String next = Character.toString(sign);
      if (!part.isEmpty() && !fits(part + next, span, size)) {
        parts.add(part.toString());
        part.setLength(0);
      }
      part.append(next);
    }
    parts.add(part.toString());
    return parts;
  }
}
