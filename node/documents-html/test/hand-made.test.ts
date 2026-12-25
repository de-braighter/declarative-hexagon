// A model need not come from `build`: it travels as JSON, and any program may make one. So the page
// must hold its own markup for a model made by hand too, or refuse it.
import assert from "node:assert/strict";
import { describe, it } from "node:test";
import { type Block, BlockKind, build, type DocumentModel } from "@de-braighter/hexagon-documents";
import { renderHtml } from "../src/index.ts";
import { assertOwnMarkup } from "./own-markup.ts";

const noImage = (path: string): never => {
  throw new Error(`no image ${path}`);
};
const model = build({ definition: { title: "T", body: "x" }, image: noImage });
const withBlock = (block: unknown): DocumentModel => ({ ...model, blocks: [block as Block] });
const withTheme = (theme: object): DocumentModel => ({ ...model, theme: { ...model.theme, ...theme } });
/** A value of a kind that the type of the model does not allow, as a model read from JSON may hold. */
const untyped = <Typed>(value: unknown): Typed => value as Typed;

const BREAK_OUT = '"><img src="http://example.invalid/x" onerror="window.x=1';
const paragraph = { kind: BlockKind.paragraph, runs: [{ text: "x" }] };
const picture = { data: new Uint8Array([1, 2, 3]), type: "png", width: 1, height: 1 };

describe("a model made by hand", () => {
  it("is refused where its alignment is none of the three", () => {
    for (const align of [BREAK_OUT, "justify", "constructor", "</style><script>", 1]) {
      assert.throws(
        () => renderHtml(withBlock({ ...paragraph, align })),
        /the alignment of a block must be one of left, center, right/,
      );
      assert.throws(() => renderHtml(withBlock({ kind: BlockKind.heading, level: 1, runs: [], align })));
      assert.throws(() => renderHtml(withBlock({ kind: BlockKind.image, image: picture, mm: 10, align })));
    }
  });

  it("is refused where the level of a heading is no whole number from 1", () => {
    for (const level of [Number.NaN, 0, 1.5, "2", undefined]) {
      assert.throws(
        () => renderHtml(withBlock({ kind: BlockKind.heading, level, runs: [] })),
        /the level of a heading must be a whole number from 1/,
      );
    }
    assert.match(renderHtml(withBlock({ kind: BlockKind.heading, level: 9, runs: [] })), /<h6><\/h6>/);
  });

  it("is refused where a picture is of no known type, or holds no bytes", () => {
    const pictureOf = (image: object) => withBlock({ kind: BlockKind.image, image, mm: 10 });
    for (const type of ["gif", "constructor", "__proto__", BREAK_OUT]) {
      assert.throws(
        () => renderHtml(pictureOf({ ...picture, type })),
        /the type of a picture must be one of png, jpg/,
      );
    }
    for (const data of ["AQID", [1, 2, 3], undefined]) {
      assert.throws(
        () => renderHtml(pictureOf({ ...picture, data })),
        /the data of a picture must be its bytes/,
      );
    }
    assert.match(renderHtml(pictureOf({ ...picture, type: "jpg" })), /src="data:image\/jpeg;base64,AQID"/);
  });
});

describe("the numbers and the names of a model made by hand", () => {
  it("is refused where a length or a share is no number within its bounds", () => {
    const rowOf = (share: unknown) => withBlock({ kind: BlockKind.row, cells: [{ share, blocks: [] }] });
    for (const share of [Number.NaN, -0.1, 1.5, 1e21, "0.5"]) {
      assert.throws(
        () => renderHtml(rowOf(share)),
        /the share of a cell of a row must be a number from 0 to 1/,
      );
    }
    for (const mm of [Number.NaN, -1, 1e21, Number.POSITIVE_INFINITY, "10"]) {
      assert.throws(
        () => renderHtml(withBlock({ kind: BlockKind.image, image: picture, mm })),
        /the width of a picture must be a number from 0 to 100000/,
      );
    }
    assert.throws(
      () => renderHtml(withTheme({ size: Number.NaN })),
      /the size of the theme must be a number from 0 to 100000/,
    );
    const margin = { ...model.page.margin, left: -1 };
    assert.throws(
      () => renderHtml({ ...model, page: { ...model.page, margin } }),
      /the left margin of the page must be a number from 0 to 100000/,
    );
  });

  it("is refused where its colour, its page size or the kind of a block is unknown", () => {
    assert.throws(() => renderHtml(withTheme({ color: "red" })), /is not six hexadecimal digits/);
    for (const size of ["A3", "constructor"]) {
      assert.throws(
        () => renderHtml({ ...model, page: { ...model.page, size: untyped(size) } }),
        /the size of the page must be one of A4, LETTER/,
      );
    }
    assert.throws(
      () => renderHtml(withBlock({ kind: "frame" })),
      /a page knows no block of the kind "frame"/,
    );
  });
});

describe("the texts of a model made by hand", () => {
  it("holds its own markup, whatever text its theme and its blocks hold", () => {
    const hostile = withTheme({ font: BREAK_OUT, total: BREAK_OUT, currency: BREAK_OUT });
    const table = {
      kind: BlockKind.table,
      columns: [{ label: BREAK_OUT, numeric: false, weight: 1 }],
      rows: [[{ value: BREAK_OUT, format: "text" }]],
      totals: [undefined],
      totalLabel: BREAK_OUT,
    };
    const list = { kind: BlockKind.list, ordered: false, items: [[{ text: "</li></ul><script>" }]] };
    const fields = {
      kind: BlockKind.fields,
      rows: [{ label: BREAK_OUT, cell: { value: 1.5, format: "money" } }],
    };
    const page = renderHtml({
      ...hostile,
      title: "</title><script>",
      blocks: untyped([table, list, fields]),
    });
    assertOwnMarkup(page);
  });

  it("is refused where its rows lie deeper in one another than a reader may follow", () => {
    const nested = (rows: number): unknown =>
      rows === 0 ? paragraph : { kind: BlockKind.row, cells: [{ share: 1, blocks: [nested(rows - 1)] }] };
    assert.match(renderHtml(withBlock(nested(100))), /<p>x<\/p>/);
    assert.throws(
      () => renderHtml(withBlock(nested(130))),
      /^Error: the model of a document: nested too deep$/,
    );
  });

  it("writes a language that is none as a text of its attribute", () => {
    assertOwnMarkup(renderHtml(withTheme({ locale: BREAK_OUT })));
  });
});
