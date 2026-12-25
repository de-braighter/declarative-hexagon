// Builds the shared cases of a model made by hand: the page of each model of
// conformance/documents/html-model-inputs.json, or its refusal. A model need not come from `build`,
// so every implementation must answer a foreign value alike. `npm run cases -w documents-html`
// writes them; conformance/documents/README.md says who reads them.
import { readFileSync, writeFileSync } from "node:fs";
import { fileURLToPath } from "node:url";
import type { DocumentModel } from "@de-braighter/hexagon-documents";
import { renderHtml } from "../src/index.ts";
import type { HtmlCase } from "./cases.ts";

type Members = Record<string, unknown>;
/** What a case changes of the base model; a member it does not name stays that of the base. */
type Change = { name: string; margin?: Members; page?: Members; theme?: Members } & Members;
type Inputs = { base: Members & { page: Members & { margin: Members }; theme: Members }; cases: Change[] };

const at = (file: string) =>
  fileURLToPath(new URL(`../../../conformance/documents/${file}`, import.meta.url));

const inputs = (): Inputs => JSON.parse(readFileSync(at("html-model-inputs.json"), "utf8")) as Inputs;

/**
 * The base model with the change of a case: its theme, its page and its margin member by member,
 * any other member whole. The models hold no picture and no day, so their JSON is the model itself.
 */
function modelOf(base: Inputs["base"], { name: _, margin, page, theme, ...members }: Change): DocumentModel {
  const changed = {
    ...base,
    ...members,
    theme: { ...base.theme, ...theme },
    page: { ...base.page, ...page, margin: { ...base.page.margin, ...margin } },
  };
  // A case may hold a value that the type of the model does not allow; that is what it asks about.
  return changed as unknown as DocumentModel;
}

function caseOf(base: Inputs["base"], change: Change): HtmlCase {
  try {
    return { name: change.name, html: renderHtml(modelOf(base, change)) };
  } catch (thrown) {
    return { name: change.name, error: (thrown as Error).message };
  }
}

export const MODEL_CASES = "html-model-cases.json";
export const storedModelCases = (): string => readFileSync(at(MODEL_CASES), "utf8");
export function modelCasesText(): string {
  const { base, cases } = inputs();
  return `${JSON.stringify(
    cases.map((change) => caseOf(base, change)),
    null,
    1,
  )}\n`;
}

if (process.argv.includes("--write")) {
  writeFileSync(at(MODEL_CASES), modelCasesText());
}
