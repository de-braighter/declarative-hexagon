import { deepStrictEqual } from "node:assert/strict";
import { readFileSync } from "node:fs";
import { describe, it } from "node:test";
import { formatsByName } from "../src/formats.ts";

const CASES = new URL("../../../conformance/http/", import.meta.url);
const FORMAT_CASE = "formats-";
const CREATED = 201;

interface HttpCase {
  readonly name: string;
  readonly requests: readonly { readonly body: string }[];
}

/** The format that each property of the shared contract of formats names, as its fixture declares it. */
const formatsByProperty = new Map(
  [
    ...readFileSync(new URL("fixtures/formats/openapi.yaml", CASES), "utf8").matchAll(
      /^ +(\w+): \{ type: string, format: ([\w-]+) \}$/gm,
    ),
  ].map(([, property = "", format = ""]) => [property, format]),
);

// The cases file is the shared fixture of this repository, written by formats_cases.py, so its form is known.
const casesOfFormats = (
  JSON.parse(readFileSync(new URL("cases.json", CASES), "utf8")) as { cases: HttpCase[] }
).cases.filter((httpCase) => httpCase.name.startsWith(FORMAT_CASE));

/** Whether the Java build accepted each probe of a case, as its answers record it. */
// The answers are written by the Java build's HttpCasesTest, one object with a status per request.
const javaAcceptsOf = (httpCase: HttpCase): boolean[] =>
  (
    JSON.parse(readFileSync(new URL(`answers/${httpCase.name}.json`, CASES), "utf8")) as { status: number }[]
  ).map((answer) => answer.status === CREATED);

/** Whether the format of the case accepts each probe here; a format that no build asserts accepts every text. */
const nodeAcceptsOf = (httpCase: HttpCase): boolean[] => {
  const property = httpCase.name.slice(FORMAT_CASE.length);
  const test = formatsByName[formatsByProperty.get(property) ?? ""];
  // Each probe is a body of one property with a text, as formats_cases.py writes it.
  const probeOf = (request: { body: string }): string => Object.values(JSON.parse(request.body) as object)[0];
  return httpCase.requests.map((request) =>
    typeof test === "function" ? test(probeOf(request)) === true : true,
  );
};

describe("each format judges the shared probes as the Java build does", () => {
  for (const httpCase of casesOfFormats) {
    it(httpCase.name, () => {
      deepStrictEqual(nodeAcceptsOf(httpCase), javaAcceptsOf(httpCase));
    });
  }
});
