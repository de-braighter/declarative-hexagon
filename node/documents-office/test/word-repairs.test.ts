// What portloom's renderer for Word got wrong and this one must not, and what its tests left open.
import assert from "node:assert/strict";
import { describe, it } from "node:test";
import { renderDocx } from "../src/index.ts";
import { modelOf, partsOf } from "./documents.ts";

const BODY = "word/document.xml";
const bodyOf = async (file: Uint8Array) => (await partsOf(file)).get(BODY) ?? "";

describe("the parts of a file of Word that must not be empty", () => {
  it("writes no table for fields without an entry, since Word calls a table without a row damaged", async () => {
    const body = await bodyOf(await renderDocx(modelOf({ body: [{ fields: {} }, "after"] })));
    assert.doesNotMatch(body, /<w:tbl>/);
    assert.match(body, /after/);
  });

  it("gives a header that writes nothing a paragraph", async () => {
    const parts = await partsOf(await renderDocx(modelOf({ header: [{ fields: {} }], body: "x" })));
    const headers = [...parts].filter(([name]) => /^word\/header\d\.xml$/.test(name));
    assert.ok(headers.length > 0);
    for (const [name, text] of headers) {
      assert.match(text, /<w:p[ >/]/, name);
    }
  });

  it("refuses blocks side by side that leave no room for one of them", async () => {
    const body = [{ row: [{ row: ["a", "b", "c", "d", "e"] }, "wide"], widths: [1, 9] }];
    await assert.rejects(renderDocx(modelOf({ body })), /5 blocks side by side leave no room/);
  });
});

describe("the page and the theme of a file of Word", () => {
  it("lays the page of a letter on its side", async () => {
    const body = await bodyOf(
      await renderDocx(modelOf({ page: { size: "LETTER", landscape: true }, body: "x" })),
    );
    assert.match(body, /<w:pgSz[^>]*w:orient="landscape"/);
    assert.match(body, /<w:pgSz[^>]*w:w="15840"/);
  });

  it("takes a colour with or without its sign, and refuses one that is no hexadecimal number", async () => {
    const parts = await partsOf(await renderDocx(modelOf({ theme: { color: "#1F3A5F" }, body: "# Head" })));
    assert.match(parts.get("word/styles.xml") ?? "", /w:val="1F3A5F"/);
    await assert.rejects(
      renderDocx(modelOf({ theme: { color: "navy" }, body: "x" })),
      /the colour "navy" of the theme/,
    );
  });
});

describe("a table of a file of Word", () => {
  it("sets numbers to the right and names the total in its first column", async () => {
    const definition = {
      body: [{ table: "l", columns: { Text: "text", Amount: "amount | money" }, sum: "Amount" }],
    };
    const body = await bodyOf(await renderDocx(modelOf(definition, { l: [{ text: "one", amount: 2 }] })));
    const rows = body.split("<w:tr>").slice(1);
    assert.equal(rows.length, 3);
    for (const row of rows) {
      assert.deepEqual(
        [...row.matchAll(/<w:jc w:val="(\w+)"\/>/g)].map((found) => found[1]),
        ["left", "right"],
      );
    }
    assert.match(rows[2] ?? "", /Total/);
  });
});
