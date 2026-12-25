# Documents, for Node.js

Builds the model of a document from a definition and an item, and judges a definition before any item is there.
It is the counterpart of [`java/documents`](../../java/documents), and a package of the [workspace](../README.md) of `node/`.
[The documentation](../../docs/documents.md) describes a definition; this file says how to work on the package.

```bash
cd node
npm ci
npm run check                  # types, format and lint
npm test
npm run cases -w documents     # writes the answers of conformance/documents anew
npm run locales -w documents   # writes the table of the locale forms anew, from the ICU of this Node.js
```

The package has no dependency at run time and its sources use no global of Node.js, so a page can build a model too. A test checks the second.

| File | Content |
| :--- | :--- |
| `src/index.ts` | What the package offers |
| `src/build.ts` | `build`: definition, data and theme to the model. `judge`: what can be said of a definition without data |
| `src/check.ts` | `check`: the core, the paths against the shape of the data, and three builds on trial |
| `src/model.ts`, `src/json.ts` | The model, and the model as JSON, as [`schema/document-model.schema.json`](../../schema/document-model.schema.json) describes it |
| `src/theme.ts`, `src/page.ts`, `src/bands.ts` | The theme, the page, the header and the footer |
| `src/blocks.ts`, `src/layout.ts`, `src/text.ts`, `src/runs.ts`, `src/cells.ts` | The blocks of a body, a text in a subset of Markdown, one value |
| `src/table.ts`, `src/table-rows.ts`, `src/table-totals.ts`, `src/formula.ts` | A table |
| `src/expression.ts`, `src/parse.ts`, `src/evaluate.ts` | The expressions of a definition |
| `src/format.ts`, `src/rounding.ts` | The formats of a value |
| `src/locale-forms.ts`, `src/written.ts`, `src/decimal.ts` | A number and a day as the text of a locale, from the table `src/locale-forms.json` alone |
| `src/shape.ts`, `src/known.ts`, `src/reading.ts`, `src/definition.ts` | The shape of data, and a definition read against it without data |
| `src/context.ts`, `src/record.ts`, `src/image.ts` | What the parts share, and the size of an image from its bytes |

## Where it comes from

`build` is the builder of portloom's `doc` 1.1.0 (portloom commit `e2efbd5`), which is being retired.
Its code was written anew here in small named parts, and its behaviour was kept: the 96 cases are answered byte for byte as before, and 70,000 mutated definitions gave the same model or the same refusal from the old build and the new one.
One input changed since: the example of an invoice named a theme file, which no definition can.

`check`, `judge` with a shape and the cases of the check are new here. They were drafted for portloom and never released there.

## The text of a number and a day

Both are written from [`schema/document-locales.json`](../../schema/document-locales.json) alone; `src/locale-forms.json` is its copy, and a test holds the two equal.
`Intl` of JavaScript and the locale data of Java differ, since each runtime ships its own version of CLDR, so neither may write a text of a document.
`test/locale-table.ts` generated the table from CLDR 48.0, as ICU 78.3 of Node.js 22 holds it. `test/locale-candidates.ts` asks that data for every tag that a language, a script and a region can form, since no runtime lists its locales.
It probes each locale, writes sample numbers, shares and days from the form it found, and leaves a locale out whose texts differ from those of `Intl`: four of 3,978, those of `blo`.
A locale whose parent writes alike is left out too, since a tag falls back to its parent. A run takes about a minute.
A new run with another Node.js changes the table where CLDR changed; read its diff and that of `text-cases.json` before it is taken.

## What it does not do

- It reads no weave file and no contract. A host hands it the shape of the data.
- It writes no file. [`node/documents-office`](../documents-office) turns the model into a file of Word or of Excel, and [`node/documents-html`](../documents-html) into a static page of HTML.
- It is not published as a package.
- It writes a day in the calendar of ISO 8601 only, and it ignores an extension of a tag, such as `-u-nu-latn`.
- With a shape that is open in any part (`any`), `check` builds nothing on trial. It then judges the core and the paths that the shape knows, and not the keys of a block.
