// A definition and its theme, opened and refused before any data is there.

import { allowOnly, BandKey, Expressions, type Options, type Source } from "./context.ts";
import { readDefinition } from "./definition.ts";
import { formOfLocale } from "./locale-forms.ts";
import type { Theme } from "./model.ts";
import { type Entries, isRecord, refuseTooDeep } from "./record.ts";

const DEFAULT_THEME: Theme = {
  font: "Arial",
  size: 10,
  color: "1F3A5F",
  locale: "en",
  currency: "EUR",
  total: "Total",
};
/** What a theme says of the page beside the look; a document may say each of them itself. */
const LAYOUT_KEYS: readonly string[] = ["page", BandKey.header, BandKey.footer];
const DOCUMENT_KEYS = ["title", "theme", "data", "body", ...LAYOUT_KEYS];
const SIGN_KEYS = ["group", "decimal"];
const TEXT_KEYS = [...SIGN_KEYS, "font", "color", "locale", "currency", "total"];
const THEME_KEYS = [...Object.keys(DEFAULT_THEME), ...SIGN_KEYS, ...LAYOUT_KEYS];
/** The font sizes in points that a page can still set. */
const SMALLEST_SIZE = 4;
const LARGEST_SIZE = 72;

/**
 * A definition as far as it is read without data. `base` is where the theme comes from, with the
 * loader of its images.
 */
export type Opened = {
  expressions: Expressions;
  own: Entries;
  base: Source;
  themeEntries: Entries;
  theme: Theme;
};

const isASize = (size: unknown): boolean =>
  typeof size === "number" && size >= SMALLEST_SIZE && size <= LARGEST_SIZE;

function refuseABadLook(entries: Entries): void {
  for (const key of TEXT_KEYS) {
    if (entries[key] !== undefined && typeof entries[key] !== "string") {
      throw new Error(`theme: ${key} must be a text`);
    }
  }
  if (entries.size !== undefined && !isASize(entries.size)) {
    throw new Error(`theme: size must be a number from ${SMALLEST_SIZE} to ${LARGEST_SIZE}`);
  }
  formOfLocale(String(entries.locale ?? DEFAULT_THEME.locale));
}

function themeOf(entries: Entries): Theme {
  const look = Object.entries(entries).filter(([key]) => !LAYOUT_KEYS.includes(key));
  // Sound: every key of the look is allowed, and refuseABadLook has checked that each holds a
  // text, or for the size a number. The spread keeps the order of the keys, which the model shows.
  return { ...DEFAULT_THEME, ...Object.fromEntries(look) } as Theme;
}

/**
 * Reads the definition and its theme as far as no data is needed, and refuses what is wrong with
 * them.
 */
export function openDefinition(source: Source, themeFile: Source | undefined, options: Options): Opened {
  const expressions = options.expressions ?? Expressions.computed;
  refuseTooDeep(source.definition, "definition");
  refuseTooDeep(themeFile?.definition, "theme");
  const own = source.definition;
  if (!isRecord(own)) {
    throw new Error("a document needs title and body");
  }
  allowOnly(own, DOCUMENT_KEYS, "document");
  const base = themeFile ?? { definition: own.theme ?? {}, image: source.image };
  const themeEntries = base.definition;
  if (!isRecord(themeEntries)) {
    throw new Error("theme: expected a file or {key: value}");
  }
  allowOnly(themeEntries, THEME_KEYS, "theme");
  refuseABadLook(themeEntries);
  if (expressions === Expressions.core || options.shape !== undefined) {
    readDefinition(own, themeEntries, expressions, options.shape);
  }
  return { expressions, own, base, themeEntries, theme: themeOf(themeEntries) };
}
