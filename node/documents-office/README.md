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
| `src/excel/workbook.ts`, `src/excel/sheet-names.ts`, `src/excel/print-bands.ts` | The file of Excel: its sheets, their names, what they print as header and footer |
| `src/excel/columns.ts`, `src/excel/sheet.ts` | The columns of a sheet and the row that the next block starts in |
| `src/excel/draw.ts`, `src/excel/draw-table.ts`, `src/excel/draw-picture.ts` | The blocks of a document on a sheet |
| `src/excel/cells.ts`, `src/excel/pieces.ts`, `src/excel/limits.ts` | One cell, a text across columns, and what Excel cannot hold |

## Dependencies

`docx` and `exceljs` at run time, pinned to one version each. The workspace overrides `unzipper` and `uuid`, which `exceljs` asks for in versions with known faults.

## Where it comes from

The renderers are those of portloom's `doc` 1.1.0 (portloom commit `e2efbd5`), which is being retired, with the repairs that intent-ui had made to its copy.
They were dense code, 108 and 200 lines in two functions. They are written anew here in small named parts, and their behaviour was kept:
for the 96 shared cases and 7,000 mutated definitions, every part of every file that the old renderers wrote, more than 4,600 files, was compared with the new one. None differs, and neither does a refusal.
The one change is the name that a file of Word carries as its creator.

## What it does not do

- It writes no PDF. portloom's renderer for PDF is not taken over.
- A file is not opened in Word or Excel by any test here. The tests read the files back with `exceljs` and as XML.
- Excel takes no image and at most 255 characters in a header or a footer, and at most 32,767 characters in a cell. A document beyond that is refused with a message, not cut.
- It is not published as a package.
