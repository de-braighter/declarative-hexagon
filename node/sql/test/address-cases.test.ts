import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { describe, it } from "node:test";
import { databaseOf } from "../src/index.ts";

interface AddressCase {
  readonly name: string;
  readonly environment: Record<string, string>;
  readonly answer: string;
  readonly node?: string;
}

const CASES_FILE = new URL("../../../conformance/sql/addresses.json", import.meta.url);
// The file is the shared cases' own, written in this form; a wrong form fails the tests below.
const cases = (JSON.parse(readFileSync(CASES_FILE, "utf8")) as { cases: AddressCase[] }).cases;

const answerOf = (environment: Record<string, string>): string => {
  try {
    return databaseOf(environment).kind;
  } catch (refusal) {
    return `refused: ${(refusal as Error).message}`;
  }
};

describe("the shared cases of the database's address", () => {
  for (const addressCase of cases) {
    it(addressCase.name, () => {
      assert.equal(answerOf(addressCase.environment), addressCase.node ?? addressCase.answer);
    });
  }
});
