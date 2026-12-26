import { deepStrictEqual } from "node:assert";
import { readFileSync } from "node:fs";
import { dirname, join, resolve } from "node:path";
import { describe as group, it } from "node:test";
import { fileURLToPath } from "node:url";
import { diskFileOf } from "@de-braighter/hexagon-files";
import { compileRules } from "@de-braighter/hexagon-rules";
import { type Agreement, agreementOf, describe, type Side } from "../src/index.ts";

const ROOT = resolve(dirname(fileURLToPath(import.meta.url)), "../../..");

interface AgreementCase extends Agreement {
  readonly name: string;
  readonly one: string;
  readonly other: string;
}

const casesOf = (): readonly AgreementCase[] => {
  const file = join(ROOT, "conformance/descriptions/agreements.json");
  // The cases are a file of this repository, which the Java build checks the same way.
  return (JSON.parse(readFileSync(file, "utf8")) as { cases: AgreementCase[] }).cases;
};

const sideOf = (weave: string): Side => ({
  name: weave,
  description: describe(diskFileOf(join(ROOT, weave)), compileRules),
});

group("every build compares two applications alike", () => {
  for (const { name, one, other, shared, problems } of casesOf()) {
    it(name, () => {
      deepStrictEqual(agreementOf(sideOf(one), sideOf(other)), { shared, problems });
    });
  }
});
