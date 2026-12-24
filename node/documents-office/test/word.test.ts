import assert from "node:assert/strict";
import { describe, it } from "node:test";
import { renderDocx } from "../src/index.ts";
import { modelOf, modelOfCase, partsOf } from "./documents.ts";

const BODY = "word/document.xml";
const bodyOf = async (file: Uint8Array) => (await partsOf(file)).get(BODY) ?? "";

describe("a file of Word", () => {
  it("is an archive that holds the body of the document", async () => {
    const file = await renderDocx(modelOf({ body: "Some words" }));
    assert.ok(file instanceof Uint8Array);
    assert.match(await bodyOf(file), /Some words/);
  });

  it("has a first header with the logo, page fields and heading styles", async () => {
    const parts = await partsOf(await renderDocx(modelOfCase("example-invoice")));
    const bands = [...parts]
      .filter(([name]) => /^word\/(header|footer)\d\.xml$/.test(name))
      .map(([, text]) => text);
    assert.equal(bands.filter((text) => text.includes("<w:drawing>")).length, 1);
    assert.ok(bands.some((text) => text.includes("NUMPAGES")));
    const body = parts.get(BODY) ?? "";
    assert.match(body, /<w:titlePg\/>/);
    assert.match(body, /w:val="Heading1"/);
    assert.match(body, /<w:tblHeader\/>/);
  });
});

describe("a table and a list of a file of Word", () => {
  it("lets a very tall row of a table break across pages, and no other", async () => {
    const rows = [{ text: "short" }, { text: "long ".repeat(200) }];
    const body = await bodyOf(await renderDocx(modelOf({ body: [{ table: "rows" }] }, { rows })));
    const written = body.split("<w:tr>").slice(1);
    assert.deepEqual(
      written.map((row) => row.includes("<w:cantSplit/>")),
      [true, true, false],
    );
  });

  it("keeps a column of amounts whole when a text beside it is long", async () => {
    const rows = [{ text: "word ".repeat(60), amount: 1234567.5 }];
    const definition = { body: [{ table: "rows", columns: { Text: "text", Amount: "amount | money" } }] };
    const body = await bodyOf(await renderDocx(modelOf(definition, { rows })));
    const [text = 0, amount = 0] = [...body.matchAll(/<w:gridCol w:w="(\d+)"\/>/g)].map((found) =>
      Number(found[1]),
    );
    assert.ok(amount > 0 && text > amount, `${text} and ${amount}`);
    // 12 signs of an amount at 12.5 twips per point of a font of 10 points, and the padding of a cell.
    assert.ok(amount >= 12 * 12.5 * 10 + 160, String(amount));
  });

  it("numbers each list anew", async () => {
    const body = await bodyOf(await renderDocx(modelOf({ body: ["1. a\n2. b", "text", "1. c"] })));
    const lists = new Set([...body.matchAll(/<w:numId w:val="(\d+)"\/>/g)].map((found) => found[1]));
    assert.equal(lists.size, 2);
  });
});

describe("the sources", () => {
  it("use no global of Node.js, so a page can render too", async () => {
    const { readdirSync, readFileSync } = await import("node:fs");
    const directory = new URL("../src/", import.meta.url);
    for (const file of readdirSync(directory, { recursive: true, encoding: "utf8" })) {
      if (file.endsWith(".ts")) {
        const text = readFileSync(new URL(file, directory), "utf8");
        assert.doesNotMatch(text, /\bBuffer\.|\bprocess\b|from "node:|require\(/, file);
      }
    }
  });
});
