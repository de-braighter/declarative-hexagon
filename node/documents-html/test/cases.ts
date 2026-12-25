// Builds the shared cases of the page: the page of each shared input whose model builds, or the
// refusal of the page. `npm run cases -w documents-html` writes them; the test compares, so a change
// of behaviour shows as a diff of the file. conformance/documents/README.md says who reads them.
import { readFileSync, writeFileSync } from "node:fs";
import { fileURLToPath } from "node:url";
import { build, readImage } from "@de-braighter/hexagon-documents";
import { renderHtml } from "../src/index.ts";

type Input = {
  name: string;
  definition: unknown;
  data?: Record<string, unknown>;
  theme?: unknown;
  images?: Record<string, string>;
};
type HtmlCase = { name: string; html: string } | { name: string; error: string };

const at = (file: string) =>
  fileURLToPath(new URL(`../../../conformance/documents/${file}`, import.meta.url));

/** The model of an input, or nothing where the model itself is refused: cases.json holds that. */
function modelOf(input: Input) {
  const image = (path: string) => readImage(Buffer.from(input.images?.[path] ?? "", "base64"), path);
  const theme = input.theme === undefined ? undefined : { definition: input.theme, image };
  try {
    return build({ definition: input.definition, image }, input.data, theme);
  } catch {
    return undefined;
  }
}

function caseOf(input: Input): HtmlCase[] {
  const model = modelOf(input);
  if (model === undefined) {
    return [];
  }
  try {
    return [{ name: input.name, html: renderHtml(model) }];
  } catch (thrown) {
    return [{ name: input.name, error: (thrown as Error).message }];
  }
}

export const HTML_CASES = "html-cases.json";
export const stored = (): string => readFileSync(at(HTML_CASES), "utf8");
export function htmlCasesText(): string {
  const inputs = JSON.parse(readFileSync(at("inputs.json"), "utf8")) as Input[];
  return `${JSON.stringify(inputs.flatMap(caseOf), null, 1)}\n`;
}

if (process.argv.includes("--write")) {
  writeFileSync(at(HTML_CASES), htmlCasesText());
}
