// Interprets a definition with its data into the neutral document model.
import { band } from "./bands.ts";
import { blocks } from "./blocks.ts";
import { plainText } from "./cells.ts";
import { at, isMap, type Map_, type Options, type Source } from "./context.ts";
import type { Scope } from "./expr.ts";
import type { Doc } from "./model.ts";
import { opened, pageOf } from "./theme.ts";

export { Expressions, type Options, type Source } from "./context.ts";
const DEFAULT_FOOTER = "| {page} / {pages}";

/**
 * Judges a definition without data, as far as that goes: its keys, its theme, in the core that it computes nothing,
 * and with a shape that each of its paths lies in the shape. What only a build finds, `check` of check.ts tries.
 */
export function judge(source: Source, themeFile?: Source, options: Options = {}): void {
  const { own, baseYaml } = opened(source, themeFile, options);
  at("page", () => pageOf(baseYaml, own));
}

export function build(source: Source, data?: Map_, themeFile?: Source, options: Options = {}): Doc {
  const { expressions, own, base, baseYaml, theme } = opened(source, themeFile, options);
  const root: Scope = { vars: data ?? (isMap(own.data) ? own.data : {}) };
  const title = at("title", () => plainText(String(own.title ?? ""), root, { theme, image: source.image, expressions }));
  const banding: Scope = { vars: { title }, parent: root };
  // The document's header or footer replaces the theme's; images resolve beside the file that names them.
  const bandOf = (key: "header" | "footer", standard: string) => {
    const mine = own[key] !== undefined;
    return at(key, () => band((mine ? own : baseYaml)[key] ?? standard, banding, { theme, image: (mine ? source : base).image, expressions, band: key }));
  };
  return { title, theme, page: at("page", () => pageOf(baseYaml, own)), header: bandOf("header", ""), footer: bandOf("footer", DEFAULT_FOOTER),
    blocks: blocks(own.body, root, { theme, image: source.image, expressions }, "body") };
}
