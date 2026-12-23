// One value of a document: a cell of a table or a field, and a text with its values filled in.
import { isMap, read, type Ctx } from "./context.ts";
import { evaluate, type Scope } from "./expr.ts";
import { infer, show } from "./format.ts";
import type { Cell } from "./model.ts";

/** `{Label: expression}` or the short form `[path, path]`, whose labels come from the paths. */
export function named(v: unknown): [string, string][] {
  if (isMap(v)) {
    // JavaScript moves a key that is a whole number before the others, so a map cannot keep such a label in its place.
    for (const label of Object.keys(v)) if (/^(0|[1-9]\d*)$/.test(label)) throw new Error(`the label "${label}" is a whole number, which a map does not keep in its place; write a list of {Label: expression}`);
    return Object.entries(v).map(([k, e]) => [k, String(e)]);
  }
  if (Array.isArray(v)) return v.map((e) => {
    if (isMap(e) && Object.keys(e).length === 1) return [Object.keys(e)[0]!, String(Object.values(e)[0])] as [string, string]; // one key, checked

    const name = String(e).split("|")[0]!.trim().split(".").at(-1)!; // split never answers an empty list
    return [name.charAt(0).toUpperCase() + name.slice(1), String(e)];
  });
  throw new Error("expected {Label: expression} or [path, …]");
}
export function cell(source: string, scope: Scope, ctx: Ctx): Cell {
  if (source.includes("{")) return { value: plainText(source, scope, ctx), format: "text" };
  const { expr, format } = read(source, ctx);
  return infer(evaluate(expr, scope), format);
}
export const fill = (source: string, scope: Scope, ctx: Ctx) => {
  const { expr, format } = read(source, ctx);
  return show(infer(evaluate(expr, scope), format), ctx.theme);
};
export const plainText = (s: string, scope: Scope, ctx: Ctx) => s.replace(/\{([^}]*)\}/g, (_, e: string) => fill(e, scope, ctx));
