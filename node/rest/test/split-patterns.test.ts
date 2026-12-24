import { strictEqual } from "node:assert/strict";
import { describe, it } from "node:test";
import { atOf, EMAIL_PATTERN } from "../src/formats/email.ts";
import { wholeOf } from "../src/formats/java-text.ts";
import { patternFormatsByName } from "../src/formats/patterns.ts";

const LONGEST = 7;
const MOST_MILLISECONDS = 1000;
const MEBIBYTE = 2 ** 20;

/** Every text of some signs up to a length. */
const textsOf = (signs: readonly string[], length: number): string[] =>
  length === 0
    ? [""]
    : ["", ...textsOf(signs, length - 1).flatMap((text) => signs.map((sign) => sign + text))];

/** The place of the `@` where the pattern splits a text, or -1 where it does not match. */
const patternAtOf = (text: string): number => {
  const user = EMAIL_PATTERN.exec(text)?.[1];
  return user === undefined ? -1 : user.length;
};

describe("the formats that replace a pattern of networknt answer as the pattern", () => {
  it("splits an email at the same @ on every text of seven signs or fewer", () => {
    const texts = [...new Set(textsOf(["a", "@", " ", "\n", "\u0085"], LONGEST))];
    const differences = texts.filter((text) => atOf(text) !== patternAtOf(text));
    strictEqual(differences.length, 0, JSON.stringify(differences.slice(0, 5)));
  });
  it("judges utc-millisec as networknt's `[0-9]+(\\.?[0-9]+)?` on every text of seven signs or fewer", () => {
    const pattern = wholeOf("[0-9]+(\\.?[0-9]+)?");
    const isUtcMillisecond = patternFormatsByName["utc-millisec"];
    const texts = [...new Set(textsOf(["1", ".", "a"], LONGEST))];
    strictEqual(texts.filter((text) => isUtcMillisecond?.(text) !== pattern.test(text)).length, 0);
  });
  it("splits a mebibyte of @ at once, which the pattern takes minutes for", () => {
    const started = Date.now();
    strictEqual(atOf(`${"@".repeat(MEBIBYTE)} `), -1);
    strictEqual(Date.now() - started < MOST_MILLISECONDS, true);
  });
});
