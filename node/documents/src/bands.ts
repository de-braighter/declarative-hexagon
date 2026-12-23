// The header and the footer of a page.
import { aligned, blocks, unbroken } from "./blocks.ts";
import { isMap, only, type Ctx } from "./context.ts";
import type { Scope } from "./expr.ts";
import type { Band, Block } from "./model.ts";
import { text } from "./text.ts";

/** `left | center | right`, a list of blocks, or `{first, rest}` for a first page of its own. */
export function band(v: unknown, scope: Scope, ctx: Ctx): Band {
  if (isMap(v) && ("first" in v || "rest" in v)) {
    only(v, ["first", "rest"], "header/footer");
    return { first: strip(v.first ?? "", scope, ctx), rest: strip(v.rest ?? "", scope, ctx) };
  }
  const both = strip(v, scope, ctx);
  return { first: both, rest: both };
}
export const partsOf = (v: unknown): string[] => typeof v === "string" && !v.trim().includes("\n")
  ? (v.match(/(?:\{[^}]*\}|[^|{])+|\|/g) ?? []).reduce<string[]>((a, t) => (t === "|" ? [...a, ""] : [...a.slice(0, -1), t.trim()]), [""]) : [];
export function strip(v: unknown, scope: Scope, ctx: Ctx): Block[] {
  if (v === "") return [];
  // The bar inside {value | format} is no separator.
  const parts = partsOf(v);
  if (parts.length > 3) throw new Error("at most three parts: left | center | right");
  if (parts.length > 1) {
    const aligns = parts.length === 2 ? (["left", "right"] as const) : (["left", "center", "right"] as const);
    return [{ kind: "row", cells: parts.map((p, i) => ({ share: 1 / parts.length, blocks: aligned(text(p, scope, ctx), aligns[i]!) })) }]; // one align per part
  }
  return unbroken(blocks(v, scope, ctx, ctx.band ?? ""), "header/footer");
}
