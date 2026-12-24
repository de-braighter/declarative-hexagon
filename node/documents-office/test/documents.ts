// The documents that the tests render, and how a test reads a file back.
import { readFileSync } from "node:fs";
import { build, type DocumentModel, readImage } from "@de-braighter/hexagon-documents";
import ExcelJS from "exceljs";
import JSZip from "jszip";

type Input = {
  name: string;
  definition: unknown;
  data?: Record<string, unknown>;
  theme?: unknown;
  images?: Record<string, string>;
};

const INPUTS = new URL("../../../conformance/documents/inputs.json", import.meta.url);
const inputs = JSON.parse(readFileSync(INPUTS, "utf8")) as Input[];

/** The model of a shared case, such as the example of an invoice. */
export function modelOfCase(name: string): DocumentModel {
  const input = inputs.find((one) => one.name === name);
  if (input === undefined) {
    throw new Error(`there is no case ${name}`);
  }
  const image = (path: string) => readImage(Buffer.from(input.images?.[path] ?? "", "base64"), path);
  const theme = input.theme === undefined ? undefined : { definition: input.theme, image };
  return build({ definition: input.definition, image }, input.data, theme);
}

const PNG_START = [0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a, 0, 0, 0, 13, 0x49, 0x48, 0x44, 0x52];
const BYTES_OF_A_SIZE = 4;
const REST_OF_HEAD = 9;

/** The start of a PNG of a size in pixels, which is all that a renderer reads of a picture. */
function pictureOf(width: number, height: number): Uint8Array {
  const bytes = new Uint8Array(PNG_START.length + 2 * BYTES_OF_A_SIZE + REST_OF_HEAD);
  bytes.set(PNG_START);
  const view = new DataView(bytes.buffer);
  view.setUint32(PNG_START.length, width);
  view.setUint32(PNG_START.length + BYTES_OF_A_SIZE, height);
  return bytes;
}

/** Every picture that a definition of a test names is 400 pixels wide and 1200 high. */
const tallPicture = (path: string) => readImage(pictureOf(400, 1200), path);

/** The model of a definition with the title T. */
export const modelOf = (definition: object, data: Record<string, unknown> = {}): DocumentModel =>
  build({ definition: { title: "T", ...definition }, image: tallPicture }, data);

export async function workbookOf(file: Uint8Array): Promise<ExcelJS.Workbook> {
  const book = new ExcelJS.Workbook();
  // exceljs types the bytes as a Buffer of Node.js and reads any array of bytes.
  await book.xlsx.load(file as unknown as ExcelJS.Buffer);
  return book;
}

/** The parts of a file of Word by their name in the archive, such as word/document.xml. */
export async function partsOf(file: Uint8Array): Promise<Map<string, string>> {
  const archive = await JSZip.loadAsync(file);
  const names = Object.keys(archive.files).filter((name) => name.endsWith(".xml"));
  const texts = await Promise.all(names.map((name) => archive.files[name]?.async("string") ?? ""));
  return new Map(names.map((name, index) => [name, texts[index] ?? ""]));
}

/** A part of a file of Excel by its name in the archive, such as xl/styles.xml. */
export async function excelPartOf(file: Uint8Array, name: string): Promise<string> {
  const archive = await JSZip.loadAsync(file);
  return (await archive.files[name]?.async("string")) ?? "";
}

/** The XML of the first sheet of a file of Excel. */
export const sheetXmlOf = (file: Uint8Array): Promise<string> =>
  excelPartOf(file, "xl/worksheets/sheet1.xml");
