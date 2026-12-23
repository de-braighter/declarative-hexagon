// Reads a definition without its data, so that a host can judge it when it is stored.
import { partsOf } from "./bands.ts";
import { named } from "./cells.ts";
import { at, CORE_SUM, Expressions, isMap, read, type Ctx, type Map_ } from "./context.ts";
import type { Expr } from "./expr.ts";
import { memberOf, rowOf, type Shape } from "./shape.ts";

/** The shape that a path is read in, and around it what encloses it, such as the document around a row. */
export type Known = { shape: Shape; parent?: Known; band?: boolean };
export const BAND_SHAPE: Shape = { title: "text" };
/** The marks of a header or a footer. They are no paths: only written just so do they stand for the page. */
export const MARKS = ["page", "pages"];
export const pathsOf = (e: Expr): string[] => (e.t === "path" ? [e.p] : e.t === "bin" ? [...pathsOf(e.l), ...pathsOf(e.r)] : e.t === "call" ? e.args.flatMap(pathsOf) : []);
export function shapeOf(path: string, known: Known): Shape {
  const [head = "", ...rest] = path.split(".");
  let holder: Known | undefined = known;
  while (holder && memberOf(holder.shape, head) === undefined) holder = holder.parent;
  const found = rest.reduce<Shape | undefined>((shape, name) => (shape === undefined ? undefined : memberOf(shape, name)), holder && memberOf(holder.shape, head));
  if (found === undefined) throw new Error(`"${path}" is not in the shape of the data`);
  return found;
}

/**
 * Reads a whole definition without its data: a branch that some data does not reach is read too, so a host can judge
 * a definition when it is stored. In the core it refuses a definition that computes, and with a shape a path that the
 * shape does not hold. It names the place as the build does.
 */
export function readDefinition(own: Map_, theme: Map_, expressions: Expressions, shape?: Shape) {
  const ctx = { expressions } as Ctx; // read() needs the profile alone
  const root: Known | undefined = shape === undefined ? undefined : { shape };
  const banding: Known | undefined = root && { shape: BAND_SHAPE, parent: root, band: true };
  /** Answers the shape of what the expression reads, where that is one path. */
  const expression = (source: unknown, known?: Known): Shape | undefined => {
    const { expr } = read(String(source), ctx);
    if (!known) return undefined;
    const shapes = pathsOf(expr).map((path) => shapeOf(path, known));
    return expr.t === "path" ? shapes[0] : "boolean";
  };
  const rows = (source: unknown, known?: Known): Known | undefined => {
    const list = expression(source, known);
    if (!known || list === undefined) return undefined;
    const row = rowOf(list);
    if (row === undefined) throw new Error(`"${String(source)}" is not a list in the shape of the data`);
    return { shape: row, parent: known, ...(known.band && { band: true }) };
  };
  const filled = (source: unknown, known?: Known) => {
    for (const [, inner = ""] of String(source).matchAll(/\{([^}]*)\}/g)) if (!(known?.band && MARKS.includes(inner))) expression(inner, known);
  };
  const value = (source: unknown, known?: Known) => { if (String(source).includes("{")) filled(source, known); else expression(source, known); };
  const values = (v: unknown, known?: Known) => { if (isMap(v) || Array.isArray(v)) for (const [, source] of named(v)) value(source, known); };
  const listed = (body: unknown, where: string, known?: Known) => (Array.isArray(body) ? body : [body]).forEach((item, i) => at(`${where}[${i + 1}]`, () => one(item, `${where}[${i + 1}]`, known)));
  const one = (item: unknown, where: string, around?: Known) => {
    if (typeof item === "string") return filled(item, around);
    if (!isMap(item)) return;
    // What stands beside `each` is read once per row, so in the scope of a row.
    const known = item.each !== undefined ? rows(item.each, around) : around;
    if (item.if !== undefined) expression(item.if, known);
    if (item.text !== undefined) filled(item.text, known);
    if (item.body !== undefined) listed(item.body, `${where}.body`, known);
    if (Array.isArray(item.row)) item.row.forEach((c, i) => listed(c, `${where}.row[${i + 1}]`, known));
    values(item.fields, known);
    if (item.table === undefined) return;
    values(item.columns, rows(item.table, known));
    if (expressions === Expressions.core && item.sum !== undefined && [item.sum].flat().length > 0) throw new Error(CORE_SUM);
    if (isMap(item.totals)) for (const source of Object.values(item.totals)) value(source, known);
  };
  const strip = (v: unknown, key: string) => (v === "" ? undefined : partsOf(v).length > 1 ? filled(v, banding) : listed(v, key, banding));
  const banded = (key: "header" | "footer") => at(key, () => {
    const v = (own[key] !== undefined ? own : theme)[key];
    if (isMap(v) && ("first" in v || "rest" in v)) { strip(v.first ?? "", key); strip(v.rest ?? "", key); }
    else if (v !== undefined) strip(v, key);
  });
  at("title", () => filled(own.title ?? "", root));
  banded("header");
  banded("footer");
  listed(own.body, "body", root);
}
