import { strictEqual } from "node:assert/strict";
import { describe, it } from "node:test";
import { isStyle, STYLE_PATTERN } from "../src/formats/style.ts";

/** Signs that each branch of the pattern reads: a blank, two line ends, the colon, the semicolon and a letter. */
const SIGNS = [" ", "\n", "\u0085", ":", ";", "a"] as const;
const LONGEST = 6;
const MOST_MILLISECONDS = 1000;
const MEBIBYTE = 2 ** 20;

/** Every text of the signs up to a length, the shortest first. */
const textsUpTo = (length: number): string[] =>
  length === 0
    ? [""]
    : textsUpTo(length - 1).flatMap((text) =>
        text.length < length - 1 ? [text] : [text, ...SIGNS.map((sign) => text + sign)],
      );

describe("isStyle answers as networknt's pattern of style", () => {
  it("on every text of six signs or fewer", () => {
    const texts = textsUpTo(LONGEST);
    const differences = texts.filter((text) => isStyle(text) !== STYLE_PATTERN.test(text));
    strictEqual(differences.length, 0, JSON.stringify(differences.slice(0, 5)));
    strictEqual(texts.length, (SIGNS.length ** (LONGEST + 1) - 1) / (SIGNS.length - 1));
  });
  it("judges a text of a mebibyte at once, which the pattern takes minutes for", () => {
    const started = Date.now();
    strictEqual(isStyle(`${" ".repeat(MEBIBYTE)}a`), false);
    strictEqual(Date.now() - started < MOST_MILLISECONDS, true);
  });
});
