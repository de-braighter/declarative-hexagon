import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { describe, it } from "node:test";
import { type Database, DatabaseKind, databaseOf } from "../src/index.ts";

interface AddressCase {
  readonly name: string;
  readonly environment: Record<string, string>;
  readonly signsIn?: boolean;
  readonly answer: string;
  readonly node?: string;
}

const CASES_FILE = new URL("../../../conformance/sql/addresses.json", import.meta.url);
// The file is the shared cases' own, written in this form; a wrong form fails the tests below.
const cases = (JSON.parse(readFileSync(CASES_FILE, "utf8")) as { cases: AddressCase[] }).cases;

const answerOf = (environment: Record<string, string>, signsIn: boolean): string => {
  try {
    return wordsOf(databaseOf(environment, signsIn));
  } catch (refusal) {
    return `refused: ${(refusal as Error).message}`;
  }
};

/** What the driver connects to, in the words of the Java test that reads the same cases. */
const wordsOf = (database: Database): string => {
  if (database.kind === DatabaseKind.memory) {
    return database.kind;
  }
  const { config, sslMode, schema } = database.address;
  return `postgresql host=${config.host} port=${config.port} database=${config.database} schema=${schema ?? "-"} tls=${sslMode} user=${config.user ?? "-"}`;
};

describe("the shared cases of the database's address", () => {
  for (const addressCase of cases) {
    it(addressCase.name, () => {
      assert.equal(
        answerOf(addressCase.environment, addressCase.signsIn ?? false),
        addressCase.node ?? addressCase.answer,
      );
    });
  }
});
