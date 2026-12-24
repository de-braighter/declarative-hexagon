// Builds the shared cases of the texts: each value in each form of a locale, as this
// implementation writes it. conformance/documents/README.md describes the files.
import { readFileSync } from "node:fs";
import { fileURLToPath } from "node:url";
import { cellOf } from "../src/format.ts";
import { build, type Format, shownTextOf, type Theme } from "../src/index.ts";
import table from "../src/locale-forms.json" with { type: "json" };

type Shown = { value: unknown; format: Format };
type Look = { locale: string; group?: string; decimal?: string; currency?: string };
type Inputs = { values: Shown[]; themes: Look[] };

const INPUTS = fileURLToPath(new URL("../../../conformance/documents/text-inputs.json", import.meta.url));
const noImage = (path: string): never => {
  throw new Error(`no image ${path}`);
};

/** The theme as a build makes it, so a refusal of a locale is that of a build. */
const themeOf = (look: Look): Theme =>
  build({ definition: { title: "T", theme: look, body: "x" }, image: noImage }).theme;

function caseOf(look: Look, values: readonly Shown[]) {
  try {
    const theme = themeOf(look);
    return { ...look, texts: values.map(({ value, format }) => shownTextOf(cellOf(value, format), theme)) };
  } catch (thrown) {
    return { ...look, error: (thrown as Error).message };
  }
}

/** One locale of each form of the table, and the themes that the inputs name. */
export function textCasesText(): string {
  const { values, themes } = JSON.parse(readFileSync(INPUTS, "utf8")) as Inputs;
  const looks = [...Object.keys(table.forms).map((locale) => ({ locale })), ...themes];
  return `${JSON.stringify({ values, cases: looks.map((look) => caseOf(look, values)) }, null, 1)}\n`;
}
