// Builds the shared cases of the files of Word and Excel: for each shared input whose model builds, a digest of every
// part that its file shows, or the refusal. `npm run cases -w documents-office` writes them, and with a folder behind
// it the parts themselves, so that two implementations can be compared line by line where a digest differs.
import { mkdirSync, readFileSync, writeFileSync } from "node:fs";
import { fileURLToPath } from "node:url";
import { build, type DocumentModel, Expressions, readImage } from "@de-braighter/hexagon-documents";
import { type Renderer, renderDocx, renderXlsx } from "../src/index.ts";
import { digestOf, excelPartsOf, type Parts, wordPartsOf } from "./parts.ts";

type Input = {
  name: string;
  definition: unknown;
  data?: Record<string, unknown>;
  theme?: unknown;
  images?: Record<string, string>;
};
type Written = Parts | { error: string };
type OfficeCase = { name: string; word: Written; excel: Written };

const at = (file: string) =>
  fileURLToPath(new URL(`../../../conformance/documents/${file}`, import.meta.url));

/** The model of an input, or nothing where the model itself is refused: cases.json holds that. */
function modelOf(input: Input): DocumentModel | undefined {
  const image = (path: string) => readImage(Buffer.from(input.images?.[path] ?? "", "base64"), path);
  const theme = input.theme === undefined ? undefined : { definition: input.theme, image };
  try {
    return build({ definition: input.definition, image }, input.data, theme, {
      expressions: Expressions.computed,
    });
  } catch {
    return undefined;
  }
}

async function partsOf(
  model: DocumentModel,
  render: Renderer,
  read: (archive: Uint8Array) => Promise<Parts>,
): Promise<Written> {
  try {
    return await read(await render(model));
  } catch (thrown) {
    return { error: (thrown as Error).message };
  }
}

const digestsOf = (written: Written): Written =>
  "error" in written
    ? written
    : Object.fromEntries(Object.entries(written).map(([part, xml]) => [part, digestOf(xml)]));

export async function wholeCases(): Promise<OfficeCase[]> {
  const inputs = JSON.parse(readFileSync(at("inputs.json"), "utf8")) as Input[];
  const cases: OfficeCase[] = [];
  for (const input of inputs) {
    const model = modelOf(input);
    if (model !== undefined) {
      cases.push({
        name: input.name,
        word: await partsOf(model, renderDocx, wordPartsOf),
        excel: await partsOf(model, renderXlsx, excelPartsOf),
      });
    }
  }
  return cases;
}

const OFFICE_CASES = "office-cases.json";
export const stored = (): string => readFileSync(at(OFFICE_CASES), "utf8");

export function officeCasesText(cases: readonly OfficeCase[]): string {
  const digests = cases.map(({ name, word, excel }) => ({
    name,
    word: digestsOf(word),
    excel: digestsOf(excel),
  }));
  return `${JSON.stringify(digests, null, 1)}\n`;
}

/** Each part as a file of its own, one element to a line. */
function writeParts(cases: readonly OfficeCase[], folder: string): void {
  for (const { name, word, excel } of cases) {
    for (const [part, xml] of [...Object.entries(word), ...Object.entries(excel)]) {
      mkdirSync(`${folder}/${name}`, { recursive: true });
      writeFileSync(`${folder}/${name}/${part}`, xml.replaceAll("><", ">\n<"));
    }
  }
}

const [, , command, folder] = process.argv;
if (command === "--write") {
  const cases = await wholeCases();
  writeFileSync(at(OFFICE_CASES), officeCasesText(cases));
  if (folder !== undefined) {
    writeParts(cases, folder);
  }
}
