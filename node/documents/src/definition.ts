// Reads a definition without its data, so that a host can judge it when it is stored.
import { isSplitBand, partsOf } from "./bands.ts";
import { BandKey, CORE_SUM, Expressions, inPlace } from "./context.ts";
import { heldBy, type Known } from "./known.ts";
import {
  knownOfRows,
  pathOfCondition,
  readLabelled,
  readText,
  readValue,
  shapeOfExpression,
} from "./reading.ts";
import { isRecord, type Entries } from "./record.ts";
import { Kind, type Shape } from "./shape.ts";

/** A header and a footer read the title of the document beside its data. */
const BAND_SHAPE: Shape = { title: Kind.text };

const namesASum = (item: Entries): boolean =>
  item.sum !== undefined && [item.sum].flat().length > 0;

function readTable(item: Entries, expressions: Expressions, known?: Known): void {
  readLabelled(item.columns, expressions, knownOfRows(item.table, expressions, known));
  if (expressions === Expressions.core && namesASum(item)) {
    throw new Error(CORE_SUM);
  }
  // A total is read beside the table, not in a row.
  for (const source of Object.values(isRecord(item.totals) ? item.totals : {})) {
    readValue(source, expressions, known);
  }
}

function readCellsOfRow(
  row: unknown,
  where: string,
  expressions: Expressions,
  known?: Known,
): void {
  const cells: unknown[] = Array.isArray(row) ? row : [];
  for (const [index, cell] of cells.entries()) {
    readEntries(cell, `${where}.row[${index + 1}]`, expressions, known);
  }
}

/**
 * Reads the `if` of a block, and answers the scope of what the block shows: where the `if` asks
 * for one path, that path holds a value there.
 */
function shownIf(condition: unknown, expressions: Expressions, known?: Known): Known | undefined {
  if (condition === undefined) {
    return known;
  }
  shapeOfExpression(condition, expressions, known);
  const path = pathOfCondition(condition, expressions);
  return known && path !== undefined ? heldBy(known, path) : known;
}

function readBlock(item: Entries, where: string, expressions: Expressions, around?: Known): void {
  // What stands beside `each` is read once per row, so in the scope of a row.
  const row = item.each === undefined ? around : knownOfRows(item.each, expressions, around);
  const known = shownIf(item.if, expressions, row);
  if (item.text !== undefined) {
    readText(item.text, expressions, known);
  }
  if (item.body !== undefined) {
    readEntries(item.body, `${where}.body`, expressions, known);
  }
  readCellsOfRow(item.row, where, expressions, known);
  readLabelled(item.fields, expressions, known);
  if (item.table !== undefined) {
    readTable(item, expressions, known);
  }
}

/**
 * Reads a body, which is one entry or a list of entries. An entry that is no text and no block, the
 * build refuses.
 */
function readEntries(body: unknown, where: string, expressions: Expressions, known?: Known): void {
  const entries: unknown[] = Array.isArray(body) ? body : [body];
  const readAt = (entry: unknown, place: string): void => {
    if (typeof entry === "string") {
      readText(entry, expressions, known);
    } else if (isRecord(entry)) {
      readBlock(entry, place, expressions, known);
    }
  };
  for (const [index, entry] of entries.entries()) {
    const place = `${where}[${index + 1}]`;
    inPlace(place, () => readAt(entry, place));
  }
}

function readStrip(value: unknown, key: BandKey, expressions: Expressions, known?: Known): void {
  if (value === "") {
    return;
  }
  if (partsOf(value).length > 1) {
    readText(value, expressions, known);
  } else {
    readEntries(value, key, expressions, known);
  }
}

/** The document's header or footer replaces the theme's. */
function readBand(
  key: BandKey,
  own: Entries,
  theme: Entries,
  expressions: Expressions,
  known?: Known,
): void {
  const band = (own[key] === undefined ? theme : own)[key];
  if (isSplitBand(band)) {
    readStrip(band.first ?? "", key, expressions, known);
    readStrip(band.rest ?? "", key, expressions, known);
  } else if (band !== undefined) {
    readStrip(band, key, expressions, known);
  }
}

/**
 * Reads a whole definition without its data: a branch that some data does not reach is read too,
 * so a host can judge a definition when it is stored. In the core it refuses a definition that
 * computes, and with a shape a path that the shape does not hold. It names the place as the build
 * does.
 */
export function readDefinition(
  own: Entries,
  theme: Entries,
  expressions: Expressions,
  shape?: Shape,
): void {
  const root: Known | undefined = shape === undefined ? undefined : { shape };
  const banding: Known | undefined = root && { shape: BAND_SHAPE, parent: root, band: true };
  inPlace("title", () => readText(own.title ?? "", expressions, root));
  for (const key of [BandKey.header, BandKey.footer]) {
    inPlace(key, () => readBand(key, own, theme, expressions, banding));
  }
  readEntries(own.body, "body", expressions, root);
}
