// What portloom's renderer for Excel got wrong and this one must not.
import assert from "node:assert/strict";
import { describe, it } from "node:test";
import { renderXlsx } from "../src/index.ts";
import { excelPartOf, modelOf, sheetXmlOf, workbookOf } from "./documents.ts";

const firstSheetOf = async (file: Uint8Array) => (await workbookOf(file)).worksheets[0];
const HIGHEST_ROW_OF_EXCEL = 409;

describe("the rows of a file of Excel", () => {
  it("cuts a word that fits no row, where the old renderer never ended", async () => {
    const body = [{ fields: { No: "n" } }, { row: ["# https://example.org/invoices/2026-0147", "right"] }];
    const sheet = await firstSheetOf(await renderXlsx(modelOf({ body }, { n: 1 })));
    const texts: string[] = [];
    sheet?.getColumn(1).eachCell((cell) => {
      texts.push(cell.text);
    });
    assert.equal(texts.slice(1).join("").replace("right", ""), "https://example.org/invoices/2026-0147");
    sheet?.eachRow((row) => {
      assert.ok((row.height ?? 0) <= HIGHEST_ROW_OF_EXCEL, String(row.height));
    });
  });

  it("gives a text of a table the room it needs beside a block that set the height of the row", async () => {
    const rows = [{ note: "word ".repeat(60) }, { note: "word ".repeat(60) }];
    const body = [{ row: ["Ada Lovelace\nSt James's Square\nLondon\nUK", { table: "l" }] }];
    const sheet = await firstSheetOf(await renderXlsx(modelOf({ body }, { l: rows })));
    const heights = [2, 3].map((row) => sheet?.getRow(row).height ?? 0);
    // 300 signs in a column of 42 characters are eight lines of 14 points at least.
    assert.ok(Math.min(...heights) >= 8 * 14, String(heights));
  });

  it("gives a picture taller than a row of Excel several rows", async () => {
    const sheet = await firstSheetOf(await renderXlsx(modelOf({ body: ["![80](scan.png)", "Text below"] })));
    const heights = [1, 2].map((row) => sheet?.getRow(row).height ?? 0);
    assert.ok(Math.max(...heights) <= HIGHEST_ROW_OF_EXCEL, String(heights));
    // 80 mm are 302 pixels wide, so 907 high, which are 680 points.
    assert.ok(heights.reduce((sum, height) => sum + height, 0) > 680, String(heights));
    assert.equal(sheet?.getCell("A3").text, "Text below");
  });

  it("ends a page once after a row, whatever the count of breaks", async () => {
    const xml = await sheetXmlOf(await renderXlsx(modelOf({ body: ["a", "---", "---", "b"] })));
    assert.equal(xml.match(/<brk /g)?.length, 1);
  });
});

describe("the tables of a file of Excel", () => {
  const columns = { Qty: "q", Price: "p | money", Amount: "q * p | money" };
  const lines = [{ q: 2, p: 1.5 }];

  it("repeats the head of the one table of a sheet, not that of a table beside a block", async () => {
    const body = [{ table: "l" }, { row: ["a", { table: "l" }] }];
    const sheet = await firstSheetOf(await renderXlsx(modelOf({ body }, { l: [{ a: 1 }] })));
    assert.equal(sheet?.pageSetup.printTitlesRow, "1:1");
  });

  it("writes a formula with the columns of its own table when the table stands beside a block", async () => {
    const body = [{ row: ["left", { table: "l", columns, sum: "Amount" }] }];
    const sheet = await firstSheetOf(await renderXlsx(modelOf({ body }, { l: lines })));
    assert.deepEqual(sheet?.getCell("E2").value, { formula: "ROUND(C2*D2,2)", result: 3 });
    assert.deepEqual(sheet?.getCell("E3").value, { formula: "SUM(E2:E2)", result: 3 });
  });

  it("shows an amount with its currency, also one that holds a quotation mark", async () => {
    const body = [{ table: "l", columns }];
    const file = await renderXlsx(modelOf({ theme: { currency: 'A"B' }, body }, { l: lines }));
    // The mark of the currency stands outside the quoted text, behind a backslash.
    const format = "&quot;A&quot;\\&quot;&quot;B&quot; #,##0.00";
    assert.ok((await excelPartOf(file, "xl/styles.xml")).includes(`formatCode="${format}"`));
  });

  it("writes a truth value as a mark and no value as an empty cell", async () => {
    const body = [{ table: "l", columns: ["done", "note"] }];
    const sheet = await firstSheetOf(
      await renderXlsx(modelOf({ body }, { l: [{ done: true, note: null }] })),
    );
    assert.deepEqual([sheet?.getCell("A2").value, sheet?.getCell("B2").value], ["✓", null]);
  });
});

describe("what a file of Excel takes from the theme and the page", () => {
  it("takes a colour with or without its sign, and refuses one that is no hexadecimal number", async () => {
    const xml = await sheetXmlOf(await renderXlsx(modelOf({ theme: { color: "#1F3A5F" }, body: "# Head" })));
    assert.doesNotMatch(xml, /#1F3A5F/);
    await assert.rejects(
      renderXlsx(modelOf({ theme: { color: "navy" }, body: "x" })),
      /the colour "navy" of the theme/,
    );
  });

  it("leaves out a sign that XML does not allow", async () => {
    const file = await renderXlsx(modelOf({ body: [{ fields: { V: "v" } }] }, { v: "x\uFFFEy" }));
    assert.equal((await firstSheetOf(file))?.getCell("B1").value, "xy");
  });

  it("prints on the paper and in the direction of the page", async () => {
    const upright = await firstSheetOf(await renderXlsx(modelOf({ body: "x" })));
    const wide = await firstSheetOf(
      await renderXlsx(modelOf({ page: { size: "LETTER", landscape: true }, body: "x" })),
    );
    assert.deepEqual([upright?.pageSetup.paperSize, upright?.pageSetup.orientation], [9, "portrait"]);
    assert.deepEqual([wide?.pageSetup.paperSize, wide?.pageSetup.orientation], [undefined, "landscape"]);
  });
});
