// The page of a document: one text that holds its sheet and its pictures, with no script and no
// address outside itself, so it can be opened, served, mailed and printed as it is.
import { type Block, type DocumentModel, refuseTooDeep, type Theme } from "@de-braighter/hexagon-documents";
import { blocksOf } from "./blocks.ts";
import { markupTextOf } from "./escape.ts";
import { sheetOf } from "./sheet.ts";

/**
 * What a browser may load for the page: its own sheet and the pictures it holds, and nothing else.
 * It is a second wall behind the escaping, so that a fault there runs no script and calls no address.
 */
const POLICY = "default-src 'none'; style-src 'unsafe-inline'; img-src data:";

/**
 * How deep the objects and lists of a model may lie in one another. A definition of the deepest
 * rows that a build takes stays below it, and no runtime reaches the end of its stack before it.
 */
const MOST_NESTED = 500;

/** A header or a footer; a band without a block leaves no element. */
function bandOf(tag: "header" | "footer", blocks: readonly Block[], theme: Theme): string[] {
  return blocks.length === 0 ? [] : [`<${tag} class="band">`, blocksOf(blocks, theme), `</${tag}>`];
}

/**
 * The page of a document. Its header and footer are those of the first page, since a page of HTML
 * is one page. A value that no sheet can hold safely, such as a colour that is no six hexadecimal
 * digits, is refused.
 */
export function renderHtml(document: DocumentModel): string {
  refuseTooDeep(document, "the model of a document", MOST_NESTED);
  const lines = [
    "<!doctype html>",
    `<html lang="${markupTextOf(document.theme.locale)}">`,
    "<head>",
    '<meta charset="utf-8">',
    '<meta name="viewport" content="width=device-width, initial-scale=1">',
    `<meta http-equiv="Content-Security-Policy" content="${POLICY}">`,
    `<title>${markupTextOf(document.title)}</title>`,
    "<style>",
    sheetOf(document),
    "</style>",
    "</head>",
    "<body>",
    ...bandOf("header", document.header.first, document.theme),
    "<main>",
    blocksOf(document.blocks, document.theme),
    "</main>",
    ...bandOf("footer", document.footer.first, document.theme),
    "</body>",
    "</html>",
    "",
  ];
  return lines.join("\n");
}
