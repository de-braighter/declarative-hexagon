package cloud.debraighter.hexagon.documents;

import cloud.debraighter.hexagon.documents.ExcelColumns.Span;
import java.util.Map;

/** The pictures of one sheet. */
final class ExcelPictures {
  private static final String DRAWING = "http://schemas.openxmlformats.org/drawingml/2006/spreadsheetDrawing";
  private static final String MAIN = "http://schemas.openxmlformats.org/drawingml/2006/main";
  /** Pixels per character of the width of a column. */
  private static final int PIXELS_PER_CHARACTER = 7;
  /** A row is measured in points, three quarters of a pixel. */
  private static final double POINTS_PER_PIXEL = 0.75;
  /** Points between a picture and the row below it. */
  private static final int ROOM_BELOW = 4;
  /** The part of a column that lies left of a picture is counted in ten thousandths of a character. */
  private static final int PARTS_PER_CHARACTER = 10_000;

  private final ExcelSheet sheet;
  private final OfficeFile file;
  private final OfficeFile.Links links = new OfficeFile.Links();
  private final StringBuilder drawn = new StringBuilder();
  private int count;

  ExcelPictures(ExcelSheet sheet, OfficeFile file) {
    this.sheet = sheet;
    this.file = file;
  }

  /** The pixels that an aligned picture stands in from the left edge of its span. */
  private static double offset(String align, double room, double width) {
    return switch (align) {
      case "right" -> room - width;
      case "center" -> (room - width) / 2;
      default -> 0;
    };
  }

  private double pixels(int column) {
    return column < sheet.widths.length ? sheet.widths[column] * PIXELS_PER_CHARACTER : 0;
  }

  void draw(Map<String, Object> block, Span span) {
    Map<String, Object> image = HtmlText.object(block.get("image"));
    double room = sheet.widthOf(span) * PIXELS_PER_CHARACTER;
    double width = Math.min(room, OfficeText.number(block.get("mm"), "the width of a picture") / OfficeText.MILLIMETRES_PER_INCH * OfficeText.PIXELS_PER_INCH);
    double height = width * OfficeText.number(image.get("height"), "the height of a picture") / OfficeText.number(image.get("width"), "the width of a picture");
    // The left edge of a picture is a part of a column, so an aligned picture starts in the column that its offset reaches.
    int column = span.from() - 1;
    double left = offset(ExcelBlocks.alignment(block), room, width);
    while (left >= pixels(column) && column < span.to() - 1) left -= pixels(column++);
    double edge = column + left / pixels(column);
    int start = (int) Math.floor(edge);
    long inset = (long) Math.floor((edge - start) * Math.floor((start < sheet.widths.length ? sheet.widths[start] : 0) * PARTS_PER_CHARACTER));
    count++;
    drawn.append("<xdr:oneCellAnchor editAs=\"oneCell\"><xdr:from><xdr:col>").append(start).append("</xdr:col><xdr:colOff>").append(inset).append("</xdr:colOff><xdr:row>")
        .append(sheet.row - 1).append("</xdr:row><xdr:rowOff>0</xdr:rowOff></xdr:from><xdr:ext cx=\"").append((long) Math.floor(width * OfficeText.UNITS_PER_PIXEL)).append("\" cy=\"")
        .append((long) Math.floor(height * OfficeText.UNITS_PER_PIXEL)).append("\"/><xdr:pic><xdr:nvPicPr><xdr:cNvPr id=\"").append(count).append("\" name=\"Picture ").append(count)
        .append("\"></xdr:cNvPr><xdr:cNvPicPr><a:picLocks noChangeAspect=\"1\"/></xdr:cNvPicPr></xdr:nvPicPr><xdr:blipFill><a:blip xmlns:r=\"").append(OfficeFile.RELATIONSHIPS)
        .append("\" r:embed=\"").append(links.add("image", "../" + file.picture(image)))
        .append("\" cstate=\"print\"/><a:stretch><a:fillRect/></a:stretch></xdr:blipFill><xdr:spPr><a:xfrm><a:off x=\"0\" y=\"0\"/><a:ext cx=\"0\" cy=\"0\"/></a:xfrm>")
        .append("<a:prstGeom prst=\"rect\"><a:avLst/></a:prstGeom></xdr:spPr></xdr:pic><xdr:clientData/></xdr:oneCellAnchor>");
    makeRoom(height * POINTS_PER_PIXEL + ROOM_BELOW);
  }

  /** A picture taller than Excel shows a row takes several rows, or it would cover what follows. */
  private void makeRoom(double points) {
    int rows = (int) Math.max(1, Math.ceil(points / ExcelSheet.HIGHEST_ROW));
    for (int index = 0; index < rows; index++) {
      sheet.raise(points / rows);
      sheet.row++;
    }
  }

  /** The reference of the sheet to its pictures, which lie in a part of their own; nothing where it has none. */
  String reference(int number, OfficeFile.Links sheetLinks) {
    if (count == 0) return "";
    String name = "drawings/drawing" + number + ".xml";
    file.part(name, "drawing", "<xdr:wsDr xmlns:xdr=\"" + DRAWING + "\" xmlns:a=\"" + MAIN + "\">" + drawn + "</xdr:wsDr>");
    file.links(name, links);
    return "<drawing r:id=\"" + sheetLinks.add("drawing", "../" + name) + "\"/>";
  }
}
