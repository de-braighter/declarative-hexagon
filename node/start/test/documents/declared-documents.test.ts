import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { describe, it } from "node:test";
import { declarationsOf, type JsonObject, memoryFilesOf } from "@de-braighter/hexagon-core";
import { type DocumentModel, jsonOf } from "@de-braighter/hexagon-documents";
import { compileRules } from "@de-braighter/hexagon-rules";
import { declaredDocumentsOf } from "../../src/documents/declared-documents.ts";

interface Case {
  readonly name: string;
  readonly contract: unknown;
  readonly documents: string;
  readonly items: readonly JsonObject[];
}

const RESOURCE = "/things";
const WEAVE = `openapi: openapi.yaml\ndocuments: documents.yaml\nresources: { ${RESOURCE}: {} }\n`;

const read = (file: string): unknown =>
  JSON.parse(readFileSync(new URL(`../../../../conformance/documents/${file}`, import.meta.url), "utf8"));

// The files of the repository, which only this test and its Java twin read.
const cases = read("declared-cases.json") as readonly Case[];
const answers = read("declared-answers.json") as Readonly<Record<string, unknown>>;

const answerOf = ({ contract, documents, items }: Case): unknown => {
  const files = memoryFilesOf({
    "weave.yaml": WEAVE,
    "openapi.yaml": JSON.stringify(contract),
    "documents.yaml": documents,
  });
  const declarations = declarationsOf({ files, path: "weave.yaml" }, compileRules);
  const { documentsByPath, problems } = declaredDocumentsOf(declarations);
  const all = [...declarations.problems, ...problems].map((problem) =>
    problem.replace("/documents.yaml", "documents.yaml"),
  );
  if (all.length > 0) {
    return { problems: all };
  }
  const document = documentsByPath.get(RESOURCE);
  assert.ok(document);
  return { models: items.map((item) => modelOrRefusalOf(document.modelOf, item)) };
};

const modelOrRefusalOf = (modelOf: (item: JsonObject) => DocumentModel, item: JsonObject): unknown => {
  try {
    return jsonOf(modelOf(item));
  } catch (error) {
    return { refusal: error instanceof Error ? error.message : String(error) };
  }
};

describe("the documents that a weave file names", () => {
  it("are asked for in every case", () => {
    assert.equal(cases.length, Object.keys(answers).length);
  });
  for (const one of cases) {
    it(one.name, () => assert.deepEqual(JSON.parse(JSON.stringify(answerOf(one))), answers[one.name]));
  }
});
