# Documents

The module [`documents`](../java/documents) builds the model of a document from a definition and an item: an invoice, a confirmation, a list.
It belongs to [documents from the contract](https://github.com/de-braighter/declarative-hexagon/issues/34). The weave file names the documents of the resources, as shown below. A caller of REST may read an item as a page of HTML; no file of Word, Excel or PDF is answered yet.

```java
Map<String, Object> model = Documents.model(definition, item, theme, images);
```

```yaml
title: Invoice {number}
body:
  - fields: { Date: date, Due: due }
  - table: lines
    columns: { Service: text, Amount: amount | money }
    totals: { Amount: net | money }
  - if: discount > 0
    text: Pay within 10 days and deduct *{discount | percent}*.
```

| Part | Meaning |
| :--- | :--- |
| `text` | `#` to `###`, paragraphs, lists, `**bold**`, `*italic*`, an image, `---` for a page break. A plain string is short for it |
| `fields` | A label and a value per line |
| `table` | A list of the item, with `columns` and with `totals` that the item holds |
| `row` | Blocks side by side, with `widths` |
| `body` | Groups blocks under one `if` or `each` |
| `if`, `each`, `align` | Apply to any block |
| `{path \| format}` | A value of the item in a text. Formats are `text`, `number`, `int`, `money`, `percent` and `date` |

## Documents of the weave file

The weave file names a file of documents with `documents: documents.yaml`, as it names `rules` and `ui`.
The file holds one definition per resource, under the path of the resource. [`schema/documents.schema.json`](../schema/documents.schema.json) describes it.

```yaml
documents:
  /customers: {}
  /invoices:
    title: Invoice {number}
    body:
      - "# Invoice {number}"
      - fields:
          Customer: customer
          Total: total | money
      - if: note
        text: "{note}"
```

An entry without a body shows the default document: the name of the item as the title, each of its values as a field and each of its lists as a table.
A property that is only written, such as a password, is left out. So is one whose name no path can read, such as `e-mail`.
The data of a document is the item of its resource, as the contract describes it.

The start checks every definition against the contract, before a request is served and without an item of the store:

- A path that the item does not hold is a mistake, such as `numbr`, with the place of its block. So is a path in a block that no item may ever reach.
- A table and an `each` need a list of the contract; a column reads a row and what lies around it.
- A definition that computes is refused, as below.
- A document of a path that is no resource, and a key that the schema does not know, are mistakes.
- The start then builds the document three times from items that it makes of the contract: one with every property, the same one with every `if` left out, and one with the required properties alone.
  So a text under the format `money`, a total of a column that the table does not have, and an image are mistakes of the start too. No image can be loaded yet.

A property that the contract declares and an item leaves out reads as no value: its field is empty and its `if` does not hold. A list reads as an empty one, and a path into an object reads no value.
A comparison needs a value, so `if: total > 100` is refused where the contract does not require `total`. A block `if: total` around it says what an item without a total shows.

Where the contract says nothing certain, such as an object without properties or a `oneOf`, every path below it is taken. The start then builds no document on trial, since no item that it could make stands for the real ones.
A trial is no proof: it finds what an item of the contract's shape shows, not what every value does, such as a text under `date` that is no day.

Both builds check the file alike, word for word: [`declared-cases.json`](../conformance/documents/declared-cases.json) holds the contracts and files they are judged by.

In Java, the registry needs the aspect: `new DeclaredDocuments().aspect()`. [`Start`](../java/start/src/main/java/cloud/debraighter/hexagon/start/Start.java) adds it, and so does the Spring starter where the module `hexagon-documents` is on the class path.
In Node.js, `node/start` reads the file; there is nothing to add.
`DeclaredDocuments.model(path, item)` answers the model of an item. The example [invoices](../example/invoices) shows both, and [`DocumentsTest`](../java/examples/src/test/java/cloud/debraighter/hexagon/examples/DocumentsTest.java) runs it.

## A document over REST

A contract says that an item may be read as a document: it declares a second media type for the answer 200 of the operation that reads one item.

```yaml
/invoices/{id}:
  get:
    responses:
      "200":
        description: OK
        content:
          application/json: { schema: { $ref: "#/components/schemas/Invoice" } }
          text/html: { schema: { type: string } }
          application/vnd.openxmlformats-officedocument.wordprocessingml.document: {}
          application/vnd.openxmlformats-officedocument.spreadsheetml.sheet: {}
```

```sh
curl -H 'Accept: text/html' http://localhost:8080/invoices/1
```

- The header `Accept` chooses the form, as RFC 9110 weighs its ranges. JSON stays the answer to a caller who names nothing, who weighs both alike, or who asks for a form that is not there.
  A browser asks for `text/html` first, so the address of an invoice shows its page.
- It is the same operation: the same person may call it, the same hooks run, and an item that is not there is the same 404. A refusal is always answered as JSON.
- An answer says `Vary: Accept`, so that a cache keeps both forms apart. A document has no `ETag`, since the tag names the item as JSON.
- The page runs no script and sends no form: its `Content-Security-Policy` forbids both, and a text of the item is escaped.
- Both builds write a page of HTML, a file of Word (`application/vnd.openxmlformats-officedocument.wordprocessingml.document`) and a file of Excel (`application/vnd.openxmlformats-officedocument.spreadsheetml.sheet`). Another media type beside a document is a mistake of the start, so a contract never promises a form that no caller gets.
  Without an entry in the file of documents, a media type of the contract changes nothing, as before.
- A file of Word or Excel is an attachment, named by the title of its document. Its header `Content-Disposition` holds the title as RFC 8187 encodes it, without the signs that a system refuses in a name.
- A PDF comes from the page: a browser prints it as one, by the size and the margins of the document.
- An item that its document cannot show, such as a text under `date` that is no day, is an error of the server.

## One form, shared

The form of a definition and the form of the model are described once, as JSON Schema: [`schema/document.schema.json`](../schema/document.schema.json) and [`schema/document-model.schema.json`](../schema/document-model.schema.json).
Both came from portloom's `doc`, which is being retired, and belong to this repository since the module for Node.js.
The model is a plain value of maps, lists, texts and numbers. A renderer for Word, Excel or PDF reads nothing else, in whatever language it is written.

[`conformance/documents`](../conformance/documents) holds 107 cases: a definition with its data, and the model or the refusal that every implementation must answer.
[`ConformanceTest`](../java/documents/src/test/java/cloud/debraighter/hexagon/documents/ConformanceTest.java) runs them all. This module answers each alike, value for value and message for message.
The cases lie there once. [`node/documents`](../node/documents) writes them and Java reads the same file, so neither holds a copy.

## In Node.js

[`node/documents`](../node/documents) is the same builder in TypeScript, without a dependency at run time, so a page can build a model too.
`node/start` hands it the documents of a weave file with the shape that the contract gives. Any other host hands it the definition and the shape of the data:

```ts
import { build, check, Expressions, jsonOf, readShape } from "@de-braighter/hexagon-documents";

const shape = readShape({ number: "text", total: "number?", lines: [{ text: "text", amount: "number" }] });
check({ definition, image }, shape);
const model = jsonOf(build({ definition, image }, item, undefined, { expressions: Expressions.core, shape }));
```

`check` judges a definition before any item is there, as the start does in Java. It takes the shape of the data in place of a contract:
a value by its kind (`text`, `number`, `boolean`, `day`), with `?` where the data may hold none, an object by its members, a list as `[row]`, and `any` where nothing is known.

- A path that the shape does not hold is refused, also in a block that some data does not reach.
- A value that may be none is refused where a number or a text is needed, such as in `total > 100`. A block that shows only `if: total` may use it so.
- A definition is then built three times on trial, as in Java, from data made of the shape.

A build that knows the shape reads a value that the item leaves out as no value. Without a shape, a path that the item lacks is refused, since it may be a typing mistake.

[83 cases](../conformance/documents/check-cases.json) say what `check` refuses, and both implementations answer them word for word: in Java `Documents.check(definition, shape, theme, images)` takes the same shape.
The cases cannot hold a key that is a whole number out of its place, since JavaScript moves such a key before the others when it reads a file. Java reads a definition and a shape in that order too, and a test of its own holds that.
An expression may nest brackets, calls and signs 100 deep; deeper, both refuse it with the same words.
The objects and lists of a definition, a theme, a shape and the data may lie 100 deep in one another; deeper, both refuse the value as `nested too deep` before they read it.
A test in each implementation reads texts of 200,000 signs within 5 seconds: opening brackets that never close, spaces before another sign, and values. That is a bound for these texts, not a proof for every text.
A value that holds one part many times, or itself, is walked once for its depth, so data of a host with such links is built as before.
The start of a Java application still judges against the contract, whose shape names no value that may be none. There the trial with the required properties alone finds a comparison of such a value, and not the reading before it.
The builder for Node.js also knows the definitions that compute, which portloom's own runtime took. A host of this project builds with the core.

[`node/documents-office`](../node/documents-office) turns the model into a file of Word or of Excel, with `renderDocx` and `renderXlsx`, by the library `docx` for Word and without one for Excel. The start loads them for the first such document alone.
The build in Java writes the same files with `WordFile.of(model)` and `ExcelFile.of(model)`, without a dependency. [`office-cases.json`](../conformance/documents/office-cases.json) holds a digest of each part that a reader sees, such as the text, the styles, the bands and the pictures, and both builds must reach it.
The parts that no reader sees, such as the order inside the archive, may differ, so the bytes of the two builds are not equal.
[`node/documents-html`](../node/documents-html) turns it into a static page of HTML, with `renderHtml`: one text without a script, a dependency or an address outside itself.
The build in Java writes the same page, sign for sign, with `HtmlPage.of(model)`, for every model of the form of `schema/document-model.schema.json`, and has no dependency for it either.
A model that has not that form is refused by both, in words of their own.
The page of each shared case lies in `conformance/documents/html-cases.json`, and `html-model-cases.json` holds the page or the refusal of models made by hand; both builds read both files.
Both serve it over REST, as above.

## A document computes nothing

A definition reads paths and compares them. It has no arithmetic and no sum: `quantity * price` is refused with its place.
An amount is a matter of a [rule](rules.md), which computes it exactly and stores it with the item. The document shows it.
So a total on paper is the total that the application has decided, not a second calculation beside it.

An amount of the format `money` is shown with two decimals, rounded half up from its decimal form.

## Limits

- REST answers no PDF. A person prints the page as one; a program that needs a PDF has to convert a page or a file itself.
- A header or a footer of Excel holds at most 255 signs, and a cell 32,767. Excel prints no picture in a band. An item that is longer is an error of the server for the file of Excel, and is shown by the page and the file of Word.
- A picture higher than 225,457 pixels fits no file of Word.
- A document has no image and no theme of its own file yet: the weave file names none.
- Only one item has a document. A list of a resource is answered as JSON.
- A number and a day are written from one table, [`schema/document-locales.json`](../schema/document-locales.json), which every implementation reads. No text follows the locale data of the Java or the Node.js that builds the document, so both write alike. The table was generated once from every locale that CLDR 48.0 holds, as ICU 78.3 reads it: 3,974 tags with the other names of a language and of a region, such as `iw` of `he` and `826` of `GB`.
- A locale that the table does not hold is refused, such as `xx` and `und`. So is a text that is no tag of a language of two or three letters with parts of one to eight signs, such as `x-private`. A tag falls back to the nearest tag without its last part, so `de-AT-x-own` is written as `de-AT`. An extension such as `-u-nu-latn` is therefore ignored: it does not change the digits.
- A day is written in the calendar of ISO 8601 also where a locale counts in another one, such as `th` or `fa`.
- The locale `blo` is left out of the table, since the table's form cannot write its percentages below zero as CLDR does.
- A label that is a whole number, such as a year, must stand in a list of `{Label: expression}`, since a map of JavaScript does not keep such a label in its place.
- The smallest number that a double holds, 5e-324, is written as 4.9e-324.
- Only the ISO form of a day is read, such as `2026-12-21`. A time after it is left out, and a day that no calendar holds is refused.
- A number of the item is read as a double, so more than 15 significant digits are not kept.
