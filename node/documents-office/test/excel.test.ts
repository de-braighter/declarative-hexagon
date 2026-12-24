import assert from "node:assert/strict";
import { describe, it } from "node:test";
import type ExcelJS from "exceljs";
import { renderXlsx } from "../src/index.ts";
import { modelOf, modelOfCase, workbookOf } from "./documents.ts";

const sheetsOf = async (file: Uint8Array) => (await workbookOf(file)).worksheets;

function valuesOf(sheet: ExcelJS.Worksheet | undefined): ExcelJS.CellValue[] {
  const values: ExcelJS.CellValue[] = [];
  sheet?.eachRow((row) => {
    row.eachCell((cell) => {
      values.push(cell.value);
    });
  });
  return values;
}

/** The result of each formula of a sheet by the formula, and "day" by each day as YYYY-MM-DD. */
function computedOf(sheet: ExcelJS.Worksheet | undefined): Record<string, unknown> {
  const found: Record<string, unknown> = {};
  sheet?.eachRow((row) => {
    row.eachCell((cell) => {
      if (cell.formula) {
        found[cell.formula] = cell.result;
      }
      if (cell.value instanceof Date) {
        found[cell.value.toISOString().slice(0, "2026-12-21".length)] = "day";
      }
    });
  });
  return found;
}

describe("the sheets and the limits of a file of Excel", () => {
  it("keeps the name of a sheet valid and tells two sheets of one name apart", async () => {
    const long = "A name of more than thirty-one signs";
    const body = ["# Member's list", `# ${long}`, `# ${long}`, "# History"];
    const names = (await sheetsOf(await renderXlsx(modelOf({ body })))).map((sheet) => sheet.name);
    assert.deepEqual(names, [
      "Member’s list",
      "A name of more than thirty-one",
      "A name of more than thirty-on 2",
      "History 2",
    ]);
  });

  it("writes a day before March 1900 as text, and a text that Excel would decode so that it stays", async () => {
    const definition = { body: [{ fields: { Born: "born", Code: "code" } }] };
    const file = await renderXlsx(modelOf(definition, { born: "1899-12-31", code: "a_x0041_b" }));
    assert.deepEqual(valuesOf((await sheetsOf(file))[0]), ["Born", "12/31/1899", "Code", "a_x0041_b"]);
  });

  it("refuses a text too long for a cell", async () => {
    const model = modelOf({ body: [{ table: "rows" }] }, { rows: [{ text: "x".repeat(32768) }] });
    await assert.rejects(renderXlsx(model), /at most 32767 characters per cell/);
  });
});

describe("the values of a file of Excel", () => {
  it("writes formulas that Excel computes, totals and days", async () => {
    const book = await workbookOf(await renderXlsx(modelOfCase("example-invoice")));
    const found = computedOf(book.getWorksheet("Invoice 2026-0147"));
    assert.equal(found["SUM(D9:D11)"], 10853.5);
    assert.equal(found["ROUND(B10*C10,2)"], 7672.5);
    assert.equal(found["2026-12-21"], "day");
  });

  it("computes an amount from the price that the row shows", async () => {
    const columns = { Qty: "q", Price: "p | money", Amount: "q * p | money" };
    const rows = [
      { q: 100, p: 1.005 },
      { q: 3, p: 0.335 },
    ];
    const model = modelOf({ body: [{ table: "l", columns, sum: "Amount" }] }, { l: rows });
    const [sheet] = await sheetsOf(await renderXlsx(model));
    assert.equal(sheet?.getCell("B2").value, 1.01);
    assert.deepEqual(sheet?.getCell("C2").value, { formula: "ROUND(A2*B2,2)", result: 101 });
    assert.deepEqual(sheet?.getCell("C4").value, { formula: "SUM(C2:C3)", result: 102.02 });
  });

  it("gives each heading of level 1 a sheet and keeps tables side by side apart", async () => {
    const sheets = await sheetsOf(await renderXlsx(modelOfCase("example-report")));
    assert.deepEqual(
      sheets.map((sheet) => sheet.name),
      ["Overview", "East", "West"],
    );
    const head = [1, 2, 3, 4, 5].map((column) => sheets[0]?.getRow(7).getCell(column).value);
    assert.deepEqual(head, ["Name", "Revenue", null, "Region", "Deviation"]);
  });
});

describe("what a file of Excel prints", () => {
  it("prints the header and the footer of the first page and of the others", async () => {
    const [sheet] = await sheetsOf(await renderXlsx(modelOfCase("example-invoice")));
    assert.equal(sheet?.headerFooter.differentFirst, true);
    assert.match(sheet?.headerFooter.firstHeader ?? "", /&R&8 Example Ltd/);
    assert.equal(sheet?.headerFooter.oddFooter, "&L&8 Example Ltd&C&8 Invoice 2026-0147&R&8 Page &P of &N");
  });

  it("refuses a header too long for Excel to print", async () => {
    const model = modelOf({ header: ["word ".repeat(60)], body: "x" });
    await assert.rejects(renderXlsx(model), /at most 255 characters per header or footer/);
  });

  it("gives a text too tall for one row several", async () => {
    const [sheet] = await sheetsOf(await renderXlsx(modelOf({ body: ["word ".repeat(4000)] })));
    assert.ok((sheet?.actualRowCount ?? 0) > 1);
    sheet?.eachRow((row) => {
      assert.ok((row.height ?? 0) <= 409, String(row.height));
    });
  });
});
