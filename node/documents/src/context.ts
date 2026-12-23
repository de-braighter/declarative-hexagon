// What every part of the builder shares: the source, the profile of expressions and the place of a refusal.
import { computes, parse } from "./expr.ts";
import type { Image, Theme } from "./model.ts";
import type { Shape } from "./shape.ts";

/** A parsed definition, or a parsed theme, and the loader for the images that it names. */
export type Source = { definition: unknown; image: (path: string) => Image };
/** `band` is set while a header or footer is built: only there {page} and {pages} exist. */
export type Ctx = { theme: Theme; image: Source["image"]; expressions: Expressions; band?: "header" | "footer" };
/**
 * What an expression may do. `core` reads paths and compares them, which every host of a document answers alike: the host
 * computes the values, by its rules or its queries. `computed` adds arithmetic, `sum`, `count`, `round` and a table's `sum`.
 */
export const Expressions = { core: "core", computed: "computed" } as const;
export type Expressions = (typeof Expressions)[keyof typeof Expressions];
/** `shape` says what the data holds: a path of the definition that it does not hold is refused, also in a branch that this data does not reach. */
export type Options = { expressions?: Expressions; shape?: Shape };
export const read = (source: string, ctx: Ctx) => {
  const parsed = parse(source);
  if (ctx.expressions === Expressions.core && computes(parsed.expr)) throw new Error(`expression "${source}": the core computes no value, so the data must hold it`);
  return parsed;
};
export type Map_ = Record<string, unknown>;
export const isMap = (v: unknown): v is Map_ => v !== null && typeof v === "object" && !Array.isArray(v) && !(v instanceof Date);
export function only(map: Map_, allowed: readonly string[], where: string) {
  for (const key of Object.keys(map)) if (!allowed.includes(key)) throw new Error(`${where}: "${key}" is unknown, allowed: ${allowed.join(", ")}`);
}
export const at = <T>(where: string, run: () => T): T => {
  try { return run(); } catch (e) {
    const message = (e as Error).message;
    throw new Error(/^(body|header|footer)\b/.test(message) ? message : `${where}: ${message}`);
  }
};

export const CORE_SUM = "sum: the core computes no value, so the data must hold the total; name it in totals";
