import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { describe, it } from "node:test";
import { build, type DocumentModel } from "@de-braighter/hexagon-documents";
import { renderHtml } from "../src/index.ts";
import { type HtmlCase, htmlCasesText, modelOfCase, stored } from "./cases.ts";
import { modelCasesText, storedModelCases } from "./model-cases.ts";
import { assertOwnMarkup } from "./own-markup.ts";

const noImage = (path: string): never => {
  throw new Error(`no image ${path}`);
};
const modelOf = (definition: object, data: Record<string, unknown> = {}): DocumentModel =>
  build({ definition: { title: "T", ...definition }, image: noImage }, data);
const mainOf = (page: string): string => page.slice(page.indexOf("<main>"), page.indexOf("</main>"));

describe("the shared cases of the page", () => {
  it("are those that this implementation answers", () => {
    assert.equal(stored(), htmlCasesText(), "run `npm run cases -w documents-html` and review the diff");
  });

  it("hold a page for every input whose model builds, and one refusal", () => {
    const cases = JSON.parse(stored()) as HtmlCase[];
    assert.equal(cases.length, 57);
    assert.deepEqual(
      cases.filter((one) => "error" in one).map((one) => one.name),
      ["html-colour-is-a-name"],
    );
  });
});

describe("the shared cases of a model made by hand", () => {
  const cases = (): HtmlCase[] => JSON.parse(storedModelCases()) as HtmlCase[];

  it("are those that this implementation answers", () => {
    assert.equal(storedModelCases(), modelCasesText(), "run `npm run cases -w documents-html`");
  });

  it("hold pages and refusals, and every page holds only its own markup", () => {
    const pages = cases().flatMap((one) => ("html" in one ? [one.html] : []));
    assert.equal(cases().length, 59);
    assert.equal(pages.length, 24);
    pages.forEach(assertOwnMarkup);
  });
});

describe("a page of a document", () => {
  it("is one whole page with its title, its language and its sheet", () => {
    const page = renderHtml(modelOf({ body: "Some words" }));
    assert.ok(page.startsWith('<!doctype html>\n<html lang="en">\n'));
    assert.match(page, /<title>T<\/title>/);
    assert.match(page, /<p>Some words<\/p>/);
    assert.ok(page.endsWith("</html>\n"));
  });

  it("holds only its own elements and attributes in every shared case", () => {
    const pages = (JSON.parse(stored()) as HtmlCase[]).flatMap((one) => ("html" in one ? [one.html] : []));
    assert.equal(pages.length, 56);
    pages.forEach(assertOwnMarkup);
  });

  it("writes every text of a definition and of its data as text", () => {
    const page = renderHtml(
      modelOf(
        { body: ["# <b>{v}</b>", { table: "rows", columns: { "<th>": "a" }, totals: undefined }] },
        { v: '<img src=x onerror="y">', rows: [{ a: "</td>'&" }] },
      ),
    );
    const main = mainOf(page);
    assert.match(main, /<h1>&lt;b&gt;&lt;img src=x onerror=&quot;y&quot;&gt;&lt;\/b&gt;<\/h1>/);
    assert.match(main, /<th scope="col">&lt;th&gt;<\/th>/);
    assert.match(main, /<td>&lt;\/td&gt;&#39;&amp;<\/td>/);
  });
});

describe("the sheet and the bands of a page", () => {
  it("quotes the font sign by sign, so it cannot end the sheet", () => {
    const model = modelOf({ body: "x" });
    const page = renderHtml({ ...model, theme: { ...model.theme, font: 'A"</style><script>' } });
    assert.equal(page.split("</style>").length, 2);
    assert.match(page, /"A\\22 \\3c \\2f style\\3e \\3c script\\3e "/);
  });

  it("shows the header and the footer of the first page, with 1 for each page field", () => {
    const page = renderHtml(modelOf({ header: "Head", footer: "{page} of {pages}", body: "x" }));
    assert.match(page, /<header class="band">[\s\S]*Head[\s\S]*<\/header>\n<main>/);
    assert.match(page, /<footer class="band">[\s\S]*1 of 1[\s\S]*<\/footer>/);
  });

  it("leaves a band without a block out", () => {
    const model = modelOf({ body: "x" });
    const page = renderHtml({ ...model, header: { first: [], rest: [] }, footer: { first: [], rest: [] } });
    assert.doesNotMatch(page, /<header|<footer/);
  });
});

describe("the blocks of a page", () => {
  it("sets a table with its head, its numbers to the right and the word for the total", () => {
    const model = modelOf(
      { body: [{ table: "rows", columns: { Name: "name", Sum: "amount | money" }, sum: "Sum" }] },
      {
        rows: [
          { name: "a", amount: 1.5 },
          { name: "b", amount: 2 },
        ],
      },
    );
    const main = mainOf(renderHtml(model));
    assert.match(main, /<th scope="col" class="is-numeric">Sum<\/th>/);
    assert.match(main, /<tfoot><tr><td>Total<\/td><td class="is-numeric">EUR 3\.50<\/td><\/tr><\/tfoot>/);
  });

  it("sets fields, lists, a row by its shares and a page break", () => {
    const body = [
      { fields: { K: "'v'" } },
      "- one\n- two\n\n1. first",
      { row: ["a", "b"], widths: [1, 3] },
      "---",
    ];
    const main = mainOf(renderHtml(modelOf({ body })));
    assert.match(main, /<table class="fields">\n<tr><th scope="row">K<\/th><td>v<\/td><\/tr>\n<\/table>/);
    assert.match(main, /<ul>\n<li>one<\/li>\n<li>two<\/li>\n<\/ul>\n<ol>\n<li>first<\/li>\n<\/ol>/);
    assert.match(main, /<div style="flex:2500 1 0%">[\s\S]*<div style="flex:7500 1 0%">/);
    assert.match(main, /<div class="page-break"><\/div>/);
  });

  it("holds a picture in the page itself", () => {
    const invoice = renderHtml(modelOfCase("example-invoice"));
    assert.match(
      invoice,
      /<img alt="" src="data:image\/png;base64,iVBORw0KGgo[A-Za-z0-9+/]*=*" style="width:calc\(4500mm\/100\)">/,
    );
  });
});

describe("the sources of the page", () => {
  it("use no global of Node.js, so a page of a browser can render too", () => {
    for (const file of ["base64", "blocks", "escape", "index", "page", "sheet", "tables"]) {
      const source = readFileSync(new URL(`../src/${file}.ts`, import.meta.url), "utf8");
      assert.doesNotMatch(source, /\bBuffer\b|\bprocess\b|node:/, file);
    }
  });
});
