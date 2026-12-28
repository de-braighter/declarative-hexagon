# Documents as files of Word and Excel, for Node.js

Turns the model of a document, as [`node/documents`](../documents) builds it, into the bytes of a file of Word or of Excel.
It is a package of its own, so that the model stays without a dependency.

```ts
import { build } from "@de-braighter/hexagon-documents";
import { renderDocx, renderXlsx } from "@de-braighter/hexagon-documents-office";

const model = build({ definition, image }, item);
const word: Uint8Array = await renderDocx(model);
const excel: Uint8Array = await renderXlsx(model);
```

Both files show the same document. Word gets heading styles, lists, page fields and a head of a table that repeats on each page.
Excel gets numbers and days as values, formulas that it computes itself, and one sheet per heading of level 1.

The sources use no global of Node.js, so a page can render too. A test checks it.

```bash
cd node
npm ci
npm run check
npm test
```

| File | Content |
| :--- | :--- |
| `src/index.ts` | What the package offers: `renderDocx`, `renderXlsx`, `Renderer` |
| `src/measures.ts` | The measures that both files share |
| `src/word/document.ts` | The file of Word: styles, page, header and footer |
| `src/word/blocks.ts`, `src/word/text.ts` | The blocks of a document as paragraphs and tables |
| `src/word/tables.ts`, `src/word/grid.ts`, `src/word/column-widths.ts` | Fields and tables, and the widths of their columns |
| `src/excel/workbook.ts`, `src/excel/sheet-names.ts`, `src/excel/print.ts`, `src/excel/print-bands.ts` | The file of Excel: its sheets, their names, what they print as header and footer |
| `src/excel/columns.ts`, `src/excel/sheet.ts` | The columns of a sheet and the row that the next block starts in |
| `src/excel/draw.ts`, `src/excel/draw-table.ts`, `src/excel/draw-picture.ts` | The blocks of a document on a sheet |
| `src/excel/cells.ts`, `src/excel/pieces.ts`, `src/excel/limits.ts` | One cell, a text across columns, and what Excel cannot hold |
| `src/excel/file/content.ts` | What a sheet holds before it is written: rows of cells, pictures, page breaks |
| `src/excel/file/styles.ts`, `src/excel/file/sheet-xml.ts`, `src/excel/file/drawing-xml.ts`, `src/excel/file/xml.ts` | The looks, the sheets and the pictures as XML |
| `src/excel/file/workbook-file.ts`, `src/excel/file/archive.ts` | The parts of the file, and the archive that holds them |

## Dependencies

`docx` and `jszip` at run time, pinned to one version each. `docx` writes the file of Word. The file of Excel is written here, as in the build in Java, and `jszip` packs it, which `docx` brings along anyway.

The tests read a file of Excel back with `exceljs`, which the renderer does not share. It asks for `unzipper` and `uuid` in versions with known faults, so the workspace overrides both. Whoever installs the npm package gets none of the three.

## Where it comes from

The renderers are those of portloom's `doc` 1.1.0 (portloom commit `e2efbd5`), which is being retired, with the repairs that one of its users had made to their copy.
They were dense code, 108 and 200 lines in two functions. They were first written anew here in small named parts with their behaviour kept:
for the 96 shared cases and 7,000 mutated definitions, every part of every file that the old renderers wrote, more than 4,600 files, was compared with the new one. None differed, and neither did a refusal.

An independent review then found faults that portloom's renderers had too. They are repaired here, each with a test, so a file may now differ from portloom's in these places:

| Was | Is |
| :--- | :--- |
| Excel: a word that fits no row of a narrow column ended the renderer with a stack overflow | The word is cut by signs |
| Excel: a text of a table beside a block that set the height of the row was cut off | The text sets the height of its row |
| Excel: with a table beside a block, the head of the wrong table repeated on each page | Only the one table of a sheet repeats its head |
| Excel: a picture taller than a row of Excel covered what follows | The picture takes several rows |
| Excel: two page breaks in a row wrote the same break twice | One break |
| Excel: U+FFFE and U+FFFF in a text made the file no XML | They are left out |
| Excel: a quotation mark in the currency broke the format of an amount | It is written outside the quoted text |
| Excel: a colour of the theme with `#`, or a name of a colour, was stored unread | `#` is taken, any other form is refused, in Word too |
| Word: fields without an entry, and a header that wrote nothing, gave a file that Word calls damaged | No table, and a paragraph in the header |
| Word: blocks side by side without room failed with a message of the library | A refusal that names the count of blocks |

`exceljs` wrote the file of Excel until version 0.2.0. For the shared cases and 400 random models, the renderer here writes what it wrote, part by part.
The one difference, in 4 of the 400, is the first column of the range that a sheet names as used, where its first row holds a picture alone.

Beside these, the files of the 96 cases are still those of portloom, part by part. The name that a file of Word carries as its creator changed.

## What it does not do

- It writes no PDF. portloom's renderer for PDF is not taken over.
- A file is not opened in Word or Excel by any test here. The tests read the files back with `exceljs` and as XML, and [`office-cases.json`](../../conformance/documents/office-cases.json) pins what each file shows; the build in Java must reach the same.
- It trusts the model to be one that `build` made. A model made by hand, such as a heading of level 4 or a row shorter than its columns, is drawn as well as it can be, not refused.
- Excel prints three texts as header or footer. An image and a table there are left out, and a heading loses its look.
- Excel takes at most 255 characters in a header or a footer, and at most 32,767 characters in a cell. A document beyond that is refused with a message, not cut.
- Excel shows no row higher than 409 points. A text of a table that needs more, in a row whose height a block beside it set, is cut off there.
- A table of very many columns gets columns in Word that are narrower than their padding.
- No test shows that `docx` and `jszip` themselves run in a page; the sources of this package use no global of Node.js.
- It is not published as a package.
