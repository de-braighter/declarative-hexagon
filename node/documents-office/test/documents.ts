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

const noImage = (path: string): never => {
  throw new Error(`no image ${path}`);
};

/** The model of a definition with the title T. */
export const modelOf = (definition: object, data: Record<string, unknown> = {}): DocumentModel =>
  build({ definition: { title: "T", ...definition }, image: noImage }, data);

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
