// Builds the shared cases: each input with the model, or the refusal, that this implementation
// answers.
// `npm run cases` writes them; the test compares, so a change of behaviour shows as a diff of the
// files.
// Every implementation, in whatever language, must answer the cases alike:
// conformance/documents/README.md.
import { readFileSync, writeFileSync } from "node:fs";
import { fileURLToPath } from "node:url";
import { build, check, Expressions, jsonOf, readImage } from "../src/index.ts";
import { textCasesText } from "./text-cases.ts";

type Input = {
  name: string;
  definition: unknown;
  data?: Record<string, unknown>;
  theme?: unknown;
  images?: Record<string, string>;
};
type CheckInput = { name: string; definition: unknown; shape: unknown; theme?: unknown };
const at = (file: string) =>
  fileURLToPath(new URL(`../../../conformance/documents/${file}`, import.meta.url));
const read = <T>(file: string) => JSON.parse(readFileSync(at(file), "utf8")) as T[];

function answerOf(input: Input, expressions: Expressions): { model: unknown } | { error: string } {
  const image = (path: string) => {
    const bytes = input.images?.[path];
    if (bytes === undefined) {
      throw new Error(`the image ${path} is not among the images of the case`);
    }
    return readImage(Buffer.from(bytes, "base64"), path);
  };
  try {
    return {
      model: jsonOf(
        build(
          { definition: input.definition, image },
          input.data,
          input.theme === undefined ? undefined : { definition: input.theme, image },
          { expressions },
        ),
      ),
    };
  } catch (thrown) {
    return { error: (thrown as Error).message };
  }
}

/**
 * `core` says that the case computes nothing: an implementation that knows only the core must
 * answer it alike.
 * A case that computes holds, as `coreError`, the refusal that such an implementation gives
 * instead.
 */
function caseOf(input: Input) {
  const answer = answerOf(input, Expressions.computed),
    inCore = answerOf(input, Expressions.core);
  const core = JSON.stringify(answer) === JSON.stringify(inCore);
  if (!core && !("error" in inCore)) {
    throw new Error(`${input.name}: the core answers a model that differs`);
  }
  return {
    ...input,
    core,
    ...answer,
    ...(!core && "error" in inCore && { coreError: inCore.error }),
  };
}

const noImage = (path: string): never => {
  throw new Error(`the image ${path} cannot be read where a definition is stored`);
};
/**
 * A case of `check`: a definition with the shape of its data, and the refusal, or null where it is
 * taken.
 */
function checkCaseOf(input: CheckInput) {
  try {
    check(
      { definition: input.definition, image: noImage },
      input.shape,
      // A case that names no theme, or null in its place, has no theme file.
      input.theme === undefined || input.theme === null
        ? undefined
        : { definition: input.theme, image: noImage },
    );
    return { ...input, error: null };
  } catch (thrown) {
    return { ...input, error: (thrown as Error).message };
  }
}

const written = (cases: unknown[]) => `${JSON.stringify(cases, null, 1)}\n`;
export const casesText = (): string => written(read<Input>("inputs.json").map(caseOf));
export const checkCasesText = (): string => written(read<CheckInput>("check-inputs.json").map(checkCaseOf));
export const stored = (file: string): string => readFileSync(at(file), "utf8");

if (process.argv.includes("--write")) {
  writeFileSync(at("cases.json"), casesText());
  writeFileSync(at("check-cases.json"), checkCasesText());
  writeFileSync(at("text-cases.json"), textCasesText());
}
