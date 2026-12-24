import assert from "node:assert/strict";
import { readdirSync, readFileSync } from "node:fs";
import { describe, it } from "node:test";
import { decimalOf } from "../src/decimal.ts";
import { formOfLocale } from "../src/locale-forms.ts";
import { writtenNumber } from "../src/written.ts";
import { stored } from "./cases.ts";
import { textCasesText } from "./text-cases.ts";

const TWO = { least: 2, most: 2 };

describe("the texts of numbers and days", () => {
  it("are those of the shared cases", () => {
    assert.equal(stored("text-cases.json"), textCasesText(), "run `npm run cases` and review the diff");
  });

  it("come from the table that every implementation reads", () => {
    const copy = readFileSync(new URL("../src/locale-forms.json", import.meta.url), "utf8");
    const source = readFileSync(new URL("../../../schema/document-locales.json", import.meta.url), "utf8");
    assert.equal(copy, source, "run `npm run locales` or copy the table by hand");
  });

  it("are written without the locale data of the runtime", () => {
    const directory = new URL("../src/", import.meta.url);
    for (const file of readdirSync(directory).filter((name) => name.endsWith(".ts"))) {
      assert.doesNotMatch(readFileSync(new URL(file, directory), "utf8"), /\bIntl\.|\.toLocale/, file);
    }
  });
});

describe("the digits of a number", () => {
  it("round half away from zero on the digits that a person reads", () => {
    const text = (value: number, most: number) => {
      const { whole, fraction } = decimalOf(value, { least: 0, most });
      return fraction === "" ? whole : `${whole}.${fraction}`;
    };
    assert.deepEqual(
      [text(1.005, 2), text(2.675, 2), text(0.5, 0), text(1.5, 0), text(0.994, 2), text(9.995, 2)],
      ["1.01", "2.68", "1", "2", "0.99", "10"],
    );
  });

  it("hold every digit of a number too large or too small for a plain text of JavaScript", () => {
    const { whole } = decimalOf(1.2345678901234566e25, TWO);
    assert.equal(whole, "12345678901234566000000000");
    assert.deepEqual(decimalOf(1e-7, { least: 0, most: 9 }), {
      negative: false,
      whole: "0",
      fraction: "0000001",
    });
  });

  it("are grouped by the sizes of the locale, and not below its least", () => {
    const text = (locale: string, value: number) => writtenNumber(value, TWO, formOfLocale(locale));
    assert.deepEqual(
      [text("en-IN", 1234567.5), text("es", 1234), text("es", 12345), text("en", 1234)],
      ["12,34,567.50", "1234,00", "12.345,00", "1,234.00"],
    );
  });

  it("fall back from a tag to the language that the table holds", () => {
    assert.equal(formOfLocale("de-x-private"), formOfLocale("de"));
    assert.equal(formOfLocale("DE-ch"), formOfLocale("de-CH"));
    assert.throws(() => formOfLocale("xx-YY"), /is not among the locales/);
  });
});
