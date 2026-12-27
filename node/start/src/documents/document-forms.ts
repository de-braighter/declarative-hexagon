import type { JsonObject } from "@de-braighter/hexagon-core";
import type { DocumentModel } from "@de-braighter/hexagon-documents";
import { renderHtml } from "@de-braighter/hexagon-documents-html";
import type { DocumentForm, WrittenDocument } from "@de-braighter/hexagon-flow";
import { dispositionOf } from "./file-name.ts";

type Writer = (model: DocumentModel) => WrittenDocument | Promise<WrittenDocument>;

/**
 * The page of a document shows what people have typed, and it comes from the address of the application. So beside its
 * own policy the answer lets it run nothing, send no form, and stand in the frame of no other page.
 */
const PAGE_HEADERS = {
  "Content-Security-Policy":
    "default-src 'none'; style-src 'unsafe-inline'; img-src data:; base-uri 'none'; form-action 'none'; " +
    "frame-ancestors 'none'; sandbox",
};

const pageOf: Writer = (model) => ({
  contentType: "text/html; charset=utf-8",
  headers: PAGE_HEADERS,
  content: renderHtml(model),
});

const WORD = "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
const EXCEL = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";

const fileOf = (
  contentType: string,
  extension: string,
  title: string,
  content: Uint8Array,
): WrittenDocument => ({
  contentType,
  headers: { "Content-Disposition": dispositionOf(title, extension) },
  content,
});

/** The writers of Word and Excel bring large libraries with them, so they are loaded for the first such document alone. */
const officeOf = () => import("@de-braighter/hexagon-documents-office");

const wordFileOf: Writer = async (model) =>
  fileOf(WORD, "docx", model.title, await (await officeOf()).renderDocx(model));

const excelFileOf: Writer = async (model) =>
  fileOf(EXCEL, "xlsx", model.title, await (await officeOf()).renderXlsx(model));

/** The media types in which this build writes a document, each with what turns a model into its bytes. */
const WRITERS_BY_TYPE: ReadonlyMap<string, Writer> = new Map([
  ["text/html", pageOf],
  [WORD, wordFileOf],
  [EXCEL, excelFileOf],
]);

/** What is wrong with the media types that a contract declares, one sentence for each that this build does not write. */
export const formMistakesOf = (mediaTypes: readonly string[]): readonly string[] =>
  mediaTypes
    .filter((type) => !WRITERS_BY_TYPE.has(type))
    .map(
      (type) =>
        `the contract declares ${type} for one item, which this build does not write. ` +
        `It writes ${[...WRITERS_BY_TYPE.keys()].sort().join(", ")}`,
    );

/** The forms of these media types, each of the document that an item fills. */
export const formsOf = (
  mediaTypes: readonly string[],
  modelOf: (item: JsonObject) => DocumentModel,
): readonly DocumentForm[] =>
  mediaTypes.flatMap((mediaType) => {
    const writer = WRITERS_BY_TYPE.get(mediaType);
    return writer === undefined ? [] : [{ mediaType, writtenOf: (item) => writer(modelOf(item)) }];
  });
