// What every part of the builder shares: the source, the profile of expressions and the place of a
// refusal.
import { computes } from "./expression.ts";
import type { Image, Theme } from "./model.ts";
import { parse, type Parsed } from "./parse.ts";
import { messageOf, type Entries } from "./record.ts";
import type { Shape } from "./shape.ts";

/** A parsed definition, or a parsed theme, and the loader for the images that it names. */
export type Source = { definition: unknown; image: (path: string) => Image };

export const BandKey = { header: "header", footer: "footer" } as const;
export type BandKey = (typeof BandKey)[keyof typeof BandKey];

/**
 * What an expression may do. `core` reads paths and compares them, which every host of a document
 * answers alike: the host computes the values, by its rules or its queries. `computed` adds
 * arithmetic, `sum`, `count`, `round` and a table's `sum`.
 */
export const Expressions = { core: "core", computed: "computed" } as const;
export type Expressions = (typeof Expressions)[keyof typeof Expressions];

/**
 * `shape` says what the data holds: a path of the definition that it does not hold is refused,
 * also in a branch that this data does not reach.
 */
export type Options = { expressions?: Expressions; shape?: Shape };

/** `band` is set while a header or a footer is built: only there {page} and {pages} exist. */
export type Context = {
  theme: Theme;
  image: Source["image"];
  expressions: Expressions;
  band?: BandKey;
};

export const CORE_SUM =
  "sum: the core computes no value, so the data must hold the total; name it in totals";
/** A message that starts so names its place already. */
const NAMES_ITS_PLACE = /^(body|header|footer)\b/;

/** Parses an expression, and refuses one that computes where the core is asked for. */
export function readExpression(source: string, expressions: Expressions): Parsed {
  const parsed = parse(source);
  if (expressions === Expressions.core && computes(parsed.expression)) {
    throw new Error(`expression "${source}": the core computes no value, so the data must hold it`);
  }
  return parsed;
}

export function allowOnly(entries: Entries, allowed: readonly string[], where: string): void {
  for (const key of Object.keys(entries)) {
    if (!allowed.includes(key)) {
      throw new Error(`${where}: "${key}" is unknown, allowed: ${allowed.join(", ")}`);
    }
  }
}

/** Runs a step and names its place in what it refuses, unless a step inside it did so already. */
export function inPlace<Answer>(where: string, run: () => Answer): Answer {
  try {
    return run();
  } catch (thrown) {
    const message = messageOf(thrown);
    throw new Error(NAMES_ITS_PLACE.test(message) ? message : `${where}: ${message}`);
  }
}
