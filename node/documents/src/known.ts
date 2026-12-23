// What is known of the data while a definition is read without it: the shape of each scope.
import { hasPlaceholder, labelledOf, PLACEHOLDER } from "./cells.ts";
import { readExpression, type Expressions } from "./context.ts";
import { ExpressionKind, pathsOf } from "./expression.ts";
import { isRecord } from "./record.ts";
import { Kind, memberOf, rowOf, type Shape } from "./shape.ts";

/**
 * The shape that a path is read in, and around it what encloses it, such as the document around
 * a row. `band` says that the scope lies in a header or a footer.
 */
export type Known = { shape: Shape; parent?: Known; band?: boolean };

/**
 * The marks of a header or a footer. They are no paths: only written just so do they stand for the
 * page.
 */
const PAGE_MARKS = ["page", "pages"];

/**
 * The nearest scope whose shape holds the first name of a path, as a row reads what stands around
 * it.
 */
function holderOf(name: string, known: Known): Known | undefined {
  let holder: Known | undefined = known;
  while (holder && memberOf(holder.shape, name) === undefined) {
    holder = holder.parent;
  }
  return holder;
}

function shapeOfPath(path: string, known: Known): Shape {
  const [head = "", ...members] = path.split(".");
  const holder = holderOf(head, known);
  const memberOrNone = (shape: Shape | undefined, name: string): Shape | undefined =>
    shape === undefined ? undefined : memberOf(shape, name);
  const found = members.reduce(memberOrNone, holder && memberOf(holder.shape, head));
  if (found === undefined) {
    throw new Error(`"${path}" is not in the shape of the data`);
  }
  return found;
}

/**
 * Reads an expression, and with a shape refuses a path that the shape does not hold.
 *
 * @returns the shape of what the expression reads where that is one path, a truth value where it
 *   compares, and undefined without a shape
 */
export function shapeOfExpression(
  source: unknown,
  expressions: Expressions,
  known?: Known,
): Shape | undefined {
  const { expression } = readExpression(String(source), expressions);
  if (!known) {
    return undefined;
  }
  const shapes = pathsOf(expression).map((path) => shapeOfPath(path, known));
  return expression.kind === ExpressionKind.path ? shapes[0] : Kind.boolean;
}

/** The scope of one row of the list that the expression reads, or undefined without a shape. */
export function knownOfRows(
  source: unknown,
  expressions: Expressions,
  known?: Known,
): Known | undefined {
  const list = shapeOfExpression(source, expressions, known);
  if (!known || list === undefined) {
    return undefined;
  }
  const row = rowOf(list);
  if (row === undefined) {
    throw new Error(`"${String(source)}" is not a list in the shape of the data`);
  }
  return { shape: row, parent: known, ...(known.band && { band: true }) };
}

/** Reads each {expression} of a text. */
export function readFilled(text: unknown, expressions: Expressions, known?: Known): void {
  for (const [, source = ""] of String(text).matchAll(PLACEHOLDER)) {
    if (!(known?.band && PAGE_MARKS.includes(source))) {
      shapeOfExpression(source, expressions, known);
    }
  }
}

/** Reads what a field, a column or a total shows: an expression, or a text with placeholders. */
export function readValue(source: unknown, expressions: Expressions, known?: Known): void {
  if (hasPlaceholder(String(source))) {
    readFilled(source, expressions, known);
  } else {
    shapeOfExpression(source, expressions, known);
  }
}

/**
 * Reads the fields of a block or the columns of a table. What is neither a map nor a list, the
 * build refuses.
 */
export function readLabelled(value: unknown, expressions: Expressions, known?: Known): void {
  if (!isRecord(value) && !Array.isArray(value)) {
    return;
  }
  for (const { source } of labelledOf(value)) {
    readValue(source, expressions, known);
  }
}
