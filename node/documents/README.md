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
| `src/shape.ts`, `src/known.ts`, `src/reading.ts`, `src/definition.ts` | The shape of data, and a definition read against it without data |
| `src/context.ts`, `src/record.ts`, `src/image.ts` | What the parts share, and the size of an image from its bytes |

## Where it comes from

`build` is the builder of portloom's `doc` 1.1.0 (portloom commit `e2efbd5`), which is being retired.
Its code was written anew here in small named parts, and its behaviour was kept: the 96 cases are answered byte for byte as before, and 70,000 mutated definitions gave the same model or the same refusal from the old build and the new one.
One input changed since: the example of an invoice named a theme file, which no definition can.

`check`, `judge` with a shape and the 43 cases of the check are new here. They were drafted for portloom and never released there.

## What it does not do

- It reads no weave file and no contract. A host hands it the shape of the data.
- It writes no file. Word, Excel and PDF are a package of their own, `node/documents-office`, which is not built yet.
- It is not published as a package.
- With a shape that is open in any part (`any`), `check` builds nothing on trial. It then judges the core and the paths that the shape knows, and not the keys of a block.
