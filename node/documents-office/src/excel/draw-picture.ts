// A picture on a sheet.
import { Align, ImageType, type Picture } from "@de-braighter/hexagon-documents";
import type ExcelJS from "exceljs";
import { MILLIMETRES_PER_INCH, PIXELS_PER_INCH } from "../measures.ts";
import type { Span } from "./columns.ts";
import { HIGHEST_ROW } from "./limits.ts";
import { type Drawing, raiseRow, widthOfSpan } from "./sheet.ts";

/** Pixels per character of the width of a column. */
const PIXELS_PER_CHARACTER = 7;
/** A row is measured in points, three quarters of a pixel. */
const POINTS_PER_PIXEL = 0.75;
/** Points between a picture and the row below it. */
const ROOM_BELOW = 4;
const EXTENSIONS = { [ImageType.png]: "png", [ImageType.jpg]: "jpeg" } as const;

/** The pixels that an aligned picture stands in from the left edge of its span. */
function offsetOf(align: Align | undefined, room: number, width: number): number {
  if (align === Align.right) {
    return room - width;
  }
  return align === Align.center ? (room - width) / 2 : 0;
}

/**
 * The left edge of a picture is a fraction of a column, so an aligned picture starts in the column
 * that its offset reaches.
 *
 * @returns the column, counted from 0, with the fraction of it that lies left of the picture
 */
function leftEdgeOf(drawing: Drawing, span: Span, offset: number): number {
  const pixelsOf = (column: number): number => (drawing.widths[column] ?? 0) * PIXELS_PER_CHARACTER;
  let column = span.from - 1;
  let left = offset;
  while (left >= pixelsOf(column) && column < span.to - 1) {
    left -= pixelsOf(column);
    column += 1;
  }
  return column + left / pixelsOf(column);
}

export function drawPicture(drawing: Drawing, picture: Picture, span: Span): void {
  const { image } = picture;
  const room = widthOfSpan(drawing, span) * PIXELS_PER_CHARACTER;
  const width = Math.min(room, (picture.mm / MILLIMETRES_PER_INCH) * PIXELS_PER_INCH);
  const height = (width * image.height) / image.width;
  const id = drawing.book.addImage({
    // exceljs types the bytes as a Buffer of Node.js and takes any array of bytes, so a page can render too.
    buffer: image.data as unknown as ExcelJS.Buffer,
    extension: EXTENSIONS[image.type],
  });
  drawing.sheet.addImage(id, {
    tl: { col: leftEdgeOf(drawing, span, offsetOf(picture.align, room, width)), row: drawing.row - 1 },
    ext: { width, height },
    editAs: "oneCell",
  });
  makeRoom(drawing, height * POINTS_PER_PIXEL + ROOM_BELOW);
}

/** A picture taller than Excel shows a row takes several rows, or it would cover what follows. */
function makeRoom(drawing: Drawing, points: number): void {
  const rows = Math.max(1, Math.ceil(points / HIGHEST_ROW));
  for (let row = 0; row < rows; row += 1) {
    raiseRow(drawing, points / rows);
    drawing.row += 1;
  }
}
