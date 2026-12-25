import { deepStrictEqual } from "node:assert";
import { readdirSync, readFileSync } from "node:fs";
import { join } from "node:path";
import { describe, it } from "node:test";
import { ROOT } from "./case-weave.ts";

/** Each word that the page says, as it asks for it by its English words. */
const ASKED = /wordOf\(\s*"([^"]*)"/g;
/** The words that the application puts into the view itself, as the labels of a search. */
const FROM_THE_APPLICATION = ["Search", "Sort by", "Start"];

const textOf = (file: string): string => readFileSync(join(ROOT, file), "utf8");

const askedWordsOf = (): readonly string[] => {
  const files = readdirSync(join(ROOT, "ui")).filter((name) => name.endsWith(".js"));
  const page = files.map((name) => textOf(join("ui", name))).join("\n");
  return [
    ...new Set([...[...page.matchAll(ASKED)].map((found) => found[1] ?? ""), ...FROM_THE_APPLICATION]),
  ].sort();
};

const namedWordsOf = (): readonly string[] => {
  // The schema is a file of this repository.
  const schema = JSON.parse(textOf("schema/ui.schema.json")) as {
    properties: { words: { properties: Record<string, unknown> } };
  };
  return Object.keys(schema.properties.words.properties).sort();
};

describe("the words of the page", () => {
  it("are the words that the schema of ui.yaml names, no more and no less", () => {
    deepStrictEqual(askedWordsOf(), namedWordsOf());
  });
});
