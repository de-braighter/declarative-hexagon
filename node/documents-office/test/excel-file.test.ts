// The archive that a file of Excel is, beside what its sheets show.
import assert from "node:assert/strict";
import { describe, it } from "node:test";
import { type DocumentModel, ImageType } from "@de-braighter/hexagon-documents";
import JSZip from "jszip";
import { renderXlsx } from "../src/index.ts";
import { excelPartOf, modelOf, modelOfCase, sheetXmlOf } from "./documents.ts";

const namesIn = async (file: Uint8Array): Promise<string[]> =>
  Object.keys((await JSZip.loadAsync(file)).files);

const picturesIn = async (file: Uint8Array): Promise<string[]> =>
  (await namesIn(file)).filter((name) => name.startsWith("xl/media/"));

/** A model with one picture per given byte, all of one size. */
function modelWithPictures(...bytes: number[]): DocumentModel {
  const blocks = bytes.map((byte) => ({
    kind: "image" as const,
    image: { type: ImageType.png, width: 10, height: 10, data: new Uint8Array([byte]) },
    mm: 20,
  }));
  return { ...modelOf({ body: "x" }), blocks };
}

describe("the archive of a file of Excel", () => {
  it("has the same bytes each time, so that a file can be compared and kept by its digest", async () => {
    const model = modelOfCase("example-invoice");
    assert.deepEqual(await renderXlsx(model), await renderXlsx(model));
    const { files } = await JSZip.loadAsync(await renderXlsx(model));
    const years = new Set(Object.values(files).map(({ date }) => date.getUTCFullYear()));
    assert.deepEqual([...years], [1980]);
  });

  it("names a type for each part, and holds each part that a relationship names", async () => {
    const file = await renderXlsx(modelWithPictures(1));
    const names = await namesIn(file);
    const types = await excelPartOf(file, "[Content_Types].xml");
    const typed = [...types.matchAll(/PartName="\/([^"]*)"/g)].map(([, name]) => name ?? "");
    const parts = names.filter((name) => name.endsWith(".xml") && name !== "[Content_Types].xml");
    assert.deepEqual(typed.sort(), parts.sort());
    for (const name of names.filter((one) => one.endsWith(".rels"))) {
      const links = await excelPartOf(file, name);
      const base = `file:///${name.replace(/_rels\/[^/]*$/, "")}`;
      for (const [, target] of links.matchAll(/Target="([^"]*)"/g)) {
        const path = new URL(target ?? "", base).pathname.slice(1);
        assert.ok(names.includes(path), `${name} names ${path}`);
      }
    }
  });

  it("holds the same picture once, and two pictures of one size apart", async () => {
    const file = await renderXlsx(modelWithPictures(1, 1, 2));
    assert.deepEqual(await picturesIn(file), ["xl/media/image1.png", "xl/media/image2.png"]);
    const drawing = await excelPartOf(file, "xl/drawings/drawing1.xml");
    assert.equal(drawing.match(/<xdr:pic>/g)?.length, 3);
  });
});

describe("the texts and the addresses in a file of Excel", () => {
  it("carries the title of the document, with the signs of XML escaped", async () => {
    const properties = await excelPartOf(
      await renderXlsx(modelOf({ title: "A & <B>", body: "x" })),
      "docProps/core.xml",
    );
    assert.match(properties, /<dc:title>A &amp; &lt;B&gt;<\/dc:title>/);
  });

  it("writes half of a sign as the sign for an unknown one, so that the part stays UTF-8", async () => {
    const file = await renderXlsx(modelOf({ body: [{ fields: { V: "v" } }] }, { v: "x\uD83Dy" }));
    assert.match(await excelPartOf(file, "xl/sharedStrings.xml"), /<t>x\uFFFDy<\/t>/);
  });

  it("names a column behind Z by two letters", async () => {
    const row = Object.fromEntries(Array.from({ length: 28 }, (_, index) => [`c${index}`, index]));
    const xml = await sheetXmlOf(await renderXlsx(modelOf({ body: [{ table: "l" }] }, { l: [row] })));
    assert.match(xml, /<c r="Z1".*<c r="AA1".*<c r="AB1"/);
  });
});
