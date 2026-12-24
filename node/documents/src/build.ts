// Builds the neutral model of a document from a definition and its data.
import { bandOf } from "./bands.ts";
import { blocksOf } from "./blocks.ts";
import { filledText } from "./cells.ts";
import { BandKey, type Context, inPlace, type Options, type Source } from "./context.ts";
import type { Scope } from "./expression.ts";
import type { Band, DocumentModel } from "./model.ts";
import { pageOf } from "./page.ts";
import { type Entries, isRecord, refuseTooDeep } from "./record.ts";
import { completedBy } from "./shape.ts";
import { openDefinition } from "./theme.ts";

export { Expressions, type Options, type Source } from "./context.ts";

/** Without a footer of its own, a document counts its pages on the right. */
const DEFAULT_FOOTER = "| {page} / {pages}";

/**
 * Judges a definition without data, as far as that goes: the keys of the document and of its
 * theme, in the core that it computes nothing, and with a shape that each of its paths lies in the
 * shape. What only a build finds, `check` of check.ts tries.
 *
 * @throws Error with the place in the definition
 */
export function judge(source: Source, themeFile?: Source, options: Options = {}): void {
  const { own, themeEntries } = openDefinition(source, themeFile, options);
  inPlace("page", () => pageOf(themeEntries, own));
}

/**
 * Builds the model of a document.
 *
 * @param data what the paths of the definition read; without it, the `data` of the definition
 * @param themeFile a theme that replaces the `theme` of the definition
 * @throws Error with the place in the definition
 */
export function build(
  source: Source,
  data?: Entries,
  themeFile?: Source,
  options: Options = {},
): DocumentModel {
  const { expressions, own, base, themeEntries, theme } = openDefinition(source, themeFile, options);
  refuseTooDeep(data, "data");
  const given = data ?? (isRecord(own.data) ? own.data : {});
  // With a shape, a value that the data may leave out reads as no value, as the shape says.
  const completed = options.shape === undefined ? given : completedBy(given, options.shape);
  const root: Scope = { values: isRecord(completed) ? completed : given };
  const context: Context = { theme, image: source.image, expressions };
  const title = inPlace("title", () => filledText(String(own.title ?? ""), root, context));
  const banding: Scope = { values: { title }, parent: root };
  // The document's header or footer replaces the theme's. An image is loaded by the source that
  // names it.
  const bandAt = (key: BandKey, standard: string): Band => {
    const from =
      own[key] === undefined
        ? { entries: themeEntries, image: base.image }
        : { entries: own, image: source.image };
    const band: Context = { theme, image: from.image, expressions, band: key };
    return inPlace(key, () => bandOf(from.entries[key] ?? standard, banding, band));
  };
  return {
    title,
    theme,
    page: inPlace("page", () => pageOf(themeEntries, own)),
    header: bandAt(BandKey.header, ""),
    footer: bandAt(BandKey.footer, DEFAULT_FOOTER),
    blocks: blocksOf(own.body, root, context, "body"),
  };
}
