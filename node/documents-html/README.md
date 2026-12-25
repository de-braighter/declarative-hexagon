# Documents as a static page of HTML, for Node.js

Turns the model of a document, as [`node/documents`](../documents) builds it, into one text: a whole page of HTML.
The page holds its sheet and its pictures. It names no script and no address outside itself, so it can be opened, served, mailed and printed as it is.

```ts
import { build } from "@de-braighter/hexagon-documents";
import { renderHtml } from "@de-braighter/hexagon-documents-html";

const page: string = renderHtml(build({ definition, image }, item));
```

The package has no dependency but the model, and its sources use no global of Node.js, so a page of a browser can render too. A test checks it.

## What a page holds

- Every text of a definition and of its data stands as text: `&`, `<`, `>` and both quotes are escaped.
- The font of the theme is quoted sign by sign in the sheet. The colour must be six hexadecimal digits, and a size or a margin a number from 0 on; any other value is refused.
- A length is written from a whole number of hundredths, such as `calc(1050pt/100)`, and a share of a row as a whole number of ten thousandths. A whole number is written alike by every runtime.
- A browser that prints the page takes the size of the paper and its margins from the sheet. On a screen the page is a column as wide as the paper.
- The measures of headings, colours and gaps are those of Word and Excel; they stand once, in `node/documents/src/measures.ts`.

## Limits

- A page of HTML is one page. It shows the header and the footer of the first page, above and below the content, and each page field reads 1. A browser that prints it on several sheets repeats neither.
- A table wider than the page is not fitted; its words break.
- No test opens a page in more than one browser. The look was checked by eye in Chromium, for the two examples.
- The build in Java writes no page yet. `conformance/documents/html-cases.json` holds the page of each shared case, so that it can answer the same text.

```bash
cd node
npm ci
npm run check
npm test
```

| File | Content |
| :--- | :--- |
| `src/index.ts` | What the package offers: `renderHtml` |
| `src/page.ts` | The whole page: head, header, content, footer |
| `src/sheet.ts` | The sheet: the paper and the look of each block |
| `src/blocks.ts`, `src/tables.ts` | The blocks of a document as elements |
| `src/escape.ts`, `src/base64.ts` | How a text, a length and the bytes of a picture enter a page |
| `test/cases.ts` | Writes the shared cases of the page |
