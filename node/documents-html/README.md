# Documents as a static page of HTML, for Node.js

Turns the model of a document, as [`node/documents`](../documents) builds it, into one text: a whole page of HTML.
The page holds its sheet and its pictures. It names no script and no address outside itself, so it can be opened, served, mailed and printed as it is.

```ts
import { build } from "@de-braighter/hexagon-documents";
import { renderHtml } from "@de-braighter/hexagon-documents-html";

const page: string = renderHtml(build({ definition, image }, item));
```

The package has no dependency but the model. Its sources name no global of Node.js, which a test checks for this package; those of the model name none either, so a page of a browser can render too.

## What a page holds

- Every text of a definition and of its data stands as text: `&`, `<`, `>` and both quotes are escaped.
- The font of the theme is quoted sign by sign in the sheet. The colour must be six hexadecimal digits, with or without `#`, and a size, a margin or a width a number from 0 to 100,000; any other value is refused.
- A model need not come from `build`. An alignment, a type of a picture, a size of the page and a kind of a block are read from closed tables, and the level of a heading must be a whole number from 1, so a model made by hand is refused where it names another.
- The page states a content security policy: its own sheet and the pictures it holds, and nothing else. A browser then runs no script and calls no address, even if the escaping had a fault.
- A length is written from a whole number of hundredths, such as `calc(1050pt/100)`, and a share of a row as a whole number of ten thousandths. A whole number is written alike by every runtime.
- A browser that prints the page takes the size of the paper and its margins from the sheet. On a screen the page is a column as wide as the paper.
- The measures of headings, colours and gaps are those of Word and Excel; they stand once for Node.js, in `node/documents/src/measures.ts`, and once for Java, in `Measures.java`; the shared pages hold the two equal. The sizes of the papers stand here in millimetres and for Word in its own unit.

## Limits

- A page of HTML is one page. It shows the header and the footer of the first page, above and below the content, and each page field reads 1. A browser that prints it on several sheets repeats neither.
- A table is not fitted to the page. A word longer than its column breaks; a number does not, so a table of many numeric columns can still leave the page.
- Several spaces in a row show as one, and spaces at the start of a line are dropped, as a browser does.
- The bytes of a picture must be a `Uint8Array`. A model read from JSON holds them as text and is refused until they are read back.
- No test opens a page in more than one browser. The look was checked by eye in Chromium, for the two examples.
- A cell is written as the model holds it and not built anew: an amount that is not rounded shows rounded, and a text under a numeric format shows as the text.
- A model whose objects and lists lie more than 500 deep in one another is refused.
- A model that has not the form of `schema/document-model.schema.json`, such as one without a title, is refused by the words of the runtime, not by words of this package. Java refuses it by words of its own.
- The build in Java writes the same page with `HtmlPage.of(model)`. It reads a model as JSON holds it, with the bytes of a picture in base64 and a day as its text, where this package reads the model in memory; so the shared cases of a model made by hand hold neither.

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
