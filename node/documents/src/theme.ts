// The theme and the page of a document, read and refused before any data is there.
import { Expressions, isMap, only, type Map_, type Options, type Source } from "./context.ts";
import { readDefinition } from "./definition.ts";
import type { Page, Theme } from "./model.ts";

export const DEFAULT_THEME: Theme = { font: "Arial", size: 10, color: "1F3A5F", locale: "en", currency: "EUR", total: "Total" };

export const LAYOUT = ["page", "header", "footer"];
export const SIGNS = ["group", "decimal"] as const;
/** The font sizes in points that a page can still set. */
export const SMALLEST_SIZE = 4, LARGEST_SIZE = 72;
/** Width and height in mm. */
export const PAPER = { A4: [210, 297], LETTER: [215.9, 279.4] } as const;

/** Reads the definition and its theme as far as no data is needed, and refuses what is wrong with them. */
export function opened(source: Source, themeFile: Source | undefined, options: Options) {
  const expressions = options.expressions ?? Expressions.computed;
  const own = source.definition;
  if (!isMap(own)) throw new Error("a document needs title and body");
  only(own, ["title", "theme", "data", "body", ...LAYOUT], "document");
  const base = themeFile ?? { definition: own.theme ?? {}, image: source.image };
  const baseYaml = base.definition;
  if (!isMap(baseYaml)) throw new Error("theme: expected a file or {key: value}");
  only(baseYaml, [...Object.keys(DEFAULT_THEME), ...SIGNS, ...LAYOUT], "theme");
  for (const key of [...SIGNS, "font", "color", "locale", "currency", "total"]) if (baseYaml[key] !== undefined && typeof baseYaml[key] !== "string") throw new Error(`theme: ${key} must be a text`);
  const size = baseYaml.size;
  if (size !== undefined && (typeof size !== "number" || !(size >= SMALLEST_SIZE && size <= LARGEST_SIZE))) throw new Error(`theme: size must be a number from ${SMALLEST_SIZE} to ${LARGEST_SIZE}`);
  try { Intl.getCanonicalLocales(String(baseYaml.locale ?? DEFAULT_THEME.locale)); } catch { throw new Error(`theme: locale "${String(baseYaml.locale)}" is not a language tag`); }
  const theme = { ...DEFAULT_THEME, ...Object.fromEntries(Object.entries(baseYaml).filter(([k]) => !LAYOUT.includes(k))) } as Theme;
  if (expressions === Expressions.core || options.shape !== undefined) readDefinition(own, baseYaml, expressions, options.shape);
  return { expressions, own, base, baseYaml, theme };
}

export function pageOf(theme: Map_, own: Map_): Page {
  for (const given of [theme.page, own.page]) if (given !== undefined && given !== null && !isMap(given)) throw new Error("expected {size, landscape, margin}");
  const p: Map_ = { size: "A4", landscape: false, margin: 20, ...(theme.page as Map_ | undefined), ...(own.page as Map_ | undefined) };
  only(p, ["size", "landscape", "margin"], "page");
  if (p.size !== "A4" && p.size !== "LETTER") throw new Error(`size "${String(p.size)}" is unknown, allowed: A4, LETTER`);
  const m: unknown[] = [p.margin].flat();
  if (![1, 2, 4].includes(m.length) || m.some((n) => typeof n !== "number" || n < 0)) throw new Error("margin: one number, [top/bottom, left/right] or [top, right, bottom, left] in mm");
  const [top, right = top, bottom = top, left = right] = m as [number, number?, number?, number?];
  const [short, long] = PAPER[p.size];
  const [width, height] = p.landscape === true ? [long, short] : [short, long];
  if (left + right >= width || top + bottom >= height) throw new Error("margin: the margins leave no room on the page");
  return { size: p.size, landscape: p.landscape === true, margin: { top, right, bottom, left } };
}
