import { strictEqual } from "node:assert/strict";
import { describe, it } from "node:test";
import { isUriTemplate, URI_TEMPLATE_PATTERN } from "../src/formats/uri-template.ts";

const LONGEST = 5;
const MOST_MILLISECONDS = 1000;
const MEBIBYTE = 2 ** 20;
const SIGNS = ["{", "}", "a", ".", "%", "4", "0", ":", "*", ",", "+", "|", "\u007f"];

/** Every text of some signs up to a length. */
const textsOf = (signs: readonly string[], length: number): string[] =>
  length === 0
    ? [""]
    : ["", ...textsOf(signs, length - 1).flatMap((text) => signs.map((sign) => sign + text))];

describe("the scan of uri-template answers as networknt's pattern", () => {
  it("judges every text of five signs or fewer as the pattern", () => {
    const texts = [...new Set(textsOf(SIGNS, LONGEST))];
    const differences = texts.filter((text) => isUriTemplate(text) !== URI_TEMPLATE_PATTERN.test(text));
    strictEqual(differences.length, 0, JSON.stringify(differences.slice(0, 5)));
  });
  it("judges prefixes of up to four digits and longer expressions as the pattern", () => {
    const texts = [
      "{a:1}",
      "{a:1234}",
      "{a:12345}",
      "{a:0}",
      "{+a.b,c*,%41:99}",
      "x{a..b}",
      "{a.}",
      "{.a}",
      "{%4g}",
    ];
    strictEqual(texts.filter((text) => isUriTemplate(text) !== URI_TEMPLATE_PATTERN.test(text)).length, 0);
  });
  it("reads a mebibyte at once, whose pattern overflows the stack", () => {
    const started = Date.now();
    strictEqual(isUriTemplate("a".repeat(MEBIBYTE)), true);
    strictEqual(isUriTemplate(`{${"a.".repeat(MEBIBYTE / 2)}a}`), true);
    strictEqual(Date.now() - started < MOST_MILLISECONDS, true);
  });
});
