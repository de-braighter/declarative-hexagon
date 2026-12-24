# The shared cases of documents

Every implementation of the document model must answer these cases alike, value for value and message for message.
They lie here once, and no implementation holds a copy.

| File | Content |
| :--- | :--- |
| `inputs.json` | A definition with its data, its theme and its images, one case per line. Written by hand |
| `cases.json` | Each input with the `model`, or the `error`, that it must answer. Generated |
| `check-inputs.json` | A definition with the shape of its data. Written by hand |
| `text-inputs.json` | Values with their formats, and themes that name a locale. Written by hand |
| `text-cases.json` | Each theme, and one locale of each form of [`schema/document-locales.json`](../../schema/document-locales.json), with the text of each value or the refusal of the locale. Generated |
| `check-cases.json` | Each of them with the refusal of the check, or `null` where the definition is taken. Generated |

`core: true` marks a case that computes nothing. A host of this project builds with the core, where a rule computes and the document shows.
A case that computes holds `coreError`, the refusal that the core must give instead.

## A new case

1. Add the input to `inputs.json` or `check-inputs.json`.
2. Run `npm run cases -w documents` in [`node`](../../node), which writes the answers.
3. Read the diff of the generated file: it must show the new case alone.
4. Run `mvn verify` in `java`, so that Java answers it alike. Raise the counts of the test in Java that reads the file (the two of `ConformanceTest`, or the one of `CheckCasesTest` or `TextCasesTest`) and of the test for Node.js.

The answers are those of the implementation for Node.js, pinned. They are no oracle of their own: a fault that it has, the cases have too.
The implementation in Java was written apart from it and is judged by them, and an independent review compared both by invented inputs.

[`schema/document.schema.json`](../../schema/document.schema.json) describes a definition and [`schema/document-model.schema.json`](../../schema/document-model.schema.json) the model.
