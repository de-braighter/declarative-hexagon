# Documents, for Node.js

Builds the model of a document from a definition and an item, and judges a definition before any item is there.
It is the first module of an implementation of Declarative Hexagon for Node.js, and the counterpart of [`java/documents`](../../java/documents).
[The documentation](../../docs/documents.md) describes a definition; this file says how to work on the module.

```bash
npm ci
npm test            # the shared cases and the tests of the module
npm run typecheck
npm run build       # dist/, plain JavaScript with its types
npm run cases       # writes the answers of conformance/documents anew
```

It needs Node.js 22.18 or later, which runs TypeScript as it is. It has no dependency at run time and uses no global of Node.js, so a page can import it.

| File | Content |
| :--- | :--- |
| `src/build.ts` | `build`: definition, data and theme to the model. `judge`: what can be said of a definition without data |
| `src/theme.ts`, `src/bands.ts` | The theme and the page; the header and the footer |
| `src/blocks.ts`, `src/table.ts`, `src/text.ts`, `src/cells.ts` | The blocks of a body, a table, a text in a subset of Markdown, one value |
| `src/definition.ts` | A definition read without data: the core, and its paths against a shape |
| `src/check.ts` | `check`: the core, the paths against the shape of the data, and three builds on trial |
| `src/shape.ts` | The shape of data, said without the data |
| `src/expr.ts`, `src/format.ts` | The expressions of a definition and the formats of a value |
| `src/json.ts` | The model as JSON, as [`schema/document-model.schema.json`](../../schema/document-model.schema.json) describes it |

A source file holds one concern and at most 200 lines, which a test checks.

## Where it comes from

The builder is that of portloom's `doc` at version 1.1.0 (portloom commit `e2efbd5`), which is being retired.
It moved here with the same behaviour: `Source.yaml` became `Source.definition`, the one file of the builder became nine, and the renderers for Word, Excel and PDF stayed behind.
It answered all 96 cases byte for byte as before the move.

## What it does not do

- It reads no weave file and no contract. A host hands it the shape of the data.
- It writes no file. Word, Excel and PDF are a later step.
- It is not published as a package yet.
- Its code is not yet written to the conventions of the implementation for Node.js: long lines, short names and functions that are too complex remain from portloom. The cases pin its behaviour, so that this can be done safely once the frame of `node/` checks it.
