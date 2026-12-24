// One value of a document: a cell of a table or a field, and a text with its values filled in.
import { type Context, readExpression } from "./context.ts";
import { evaluate } from "./evaluate.ts";
import type { Scope } from "./expression.ts";
import { cellOf, shownTextOf } from "./format.ts";
import { type Cell, Format } from "./model.ts";
import { isRecord, isWholeNumber } from "./record.ts";

/** An expression with the label under which a field or a column shows it. */
export type Labelled = { label: string; source: string };

/** A value in a text, written as {expression}. */
const PLACEHOLDER = /\{([^}]*)\}/g;
/**
 * Where the last closing bracket of a text ends. No placeholder starts past it, and a search there
 * would read the rest of the text once for each opening bracket.
 */
export const closedLengthOf = (text: string): number => text.lastIndexOf("}") + 1;

/** The expressions of the placeholders of a text, in their order. */
export function placeholdersOf(text: string): string[] {
  const closed = text.slice(0, closedLengthOf(text));
  return Array.from(closed.matchAll(PLACEHOLDER), ([, source = ""]) => source);
}
export const hasPlaceholder = (source: string): boolean => source.includes("{");

function refuseAWholeNumber(label: string): void {
  if (isWholeNumber(label)) {
    throw new Error(
      `the label "${label}" is a whole number, which a map does not keep in its place; ` +
        "write a list of {Label: expression}",
    );
  }
}

/** The label of the short form: the last name of the path, with a capital. */
function labelOfPath(source: string): string {
  const [path = ""] = source.split("|");
  const name = path.trim().split(".").at(-1) ?? "";
  return name.charAt(0).toUpperCase() + name.slice(1);
}

/** An entry of a list: `{Label: expression}`, or a path whose label comes from its last name. */
function labelledOfEntry(entry: unknown): Labelled {
  const [only, ...others] = isRecord(entry) ? Object.entries(entry) : [];
  if (only !== undefined && others.length === 0) {
    return { label: only[0], source: String(only[1]) };
  }
  return { label: labelOfPath(String(entry)), source: String(entry) };
}

/** `{Label: expression}`, a list of such, or the short form `[path, path]`. */
export function labelledOf(value: unknown): Labelled[] {
  if (isRecord(value)) {
    Object.keys(value).forEach(refuseAWholeNumber);
    return Object.entries(value).map(([label, source]) => ({ label, source: String(source) }));
  }
  if (Array.isArray(value)) {
    return value.map(labelledOfEntry);
  }
  throw new Error("expected {Label: expression} or [path, …]");
}

/** The text that a page shows for an expression. */
export function shownValueOf(source: string, scope: Scope, context: Context): string {
  const { expression, format } = readExpression(source, context.expressions);
  return shownTextOf(cellOf(evaluate(expression, scope), format), context.theme);
}

/** A text with each {expression} replaced by what it shows. */
export function filledText(text: string, scope: Scope, context: Context): string {
  const closedLength = closedLengthOf(text);
  const shownOf = (_whole: string, source: string): string => shownValueOf(source, scope, context);
  return text.slice(0, closedLength).replace(PLACEHOLDER, shownOf) + text.slice(closedLength);
}

/** The cell of an expression, or of a text with placeholders, which is a text. */
export function cellOfSource(source: string, scope: Scope, context: Context): Cell {
  if (hasPlaceholder(source)) {
    return { value: filledText(source, scope, context), format: Format.text };
  }
  const { expression, format } = readExpression(source, context.expressions);
  return cellOf(evaluate(expression, scope), format);
}
