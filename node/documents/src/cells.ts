// One value of a document: a cell of a table or a field, and a text with its values filled in.
import { readExpression, type Context } from "./context.ts";
import { evaluate } from "./evaluate.ts";
import type { Scope } from "./expression.ts";
import { cellOf, shownTextOf } from "./format.ts";
import { Format, type Cell } from "./model.ts";
import { isRecord, isWholeNumber } from "./record.ts";

/** An expression with the label under which a field or a column shows it. */
export type Labelled = { label: string; source: string };

/** A value in a text, written as {expression}. */
export const PLACEHOLDER = /\{([^}]*)\}/g;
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
export const filledText = (text: string, scope: Scope, context: Context): string =>
  text.replace(PLACEHOLDER, (_whole, source: string) => shownValueOf(source, scope, context));

/** The cell of an expression, or of a text with placeholders, which is a text. */
export function cellOfSource(source: string, scope: Scope, context: Context): Cell {
  if (hasPlaceholder(source)) {
    return { value: filledText(source, scope, context), format: Format.text };
  }
  const { expression, format } = readExpression(source, context.expressions);
  return cellOf(evaluate(expression, scope), format);
}
