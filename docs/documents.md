# Documents

The module [`documents`](../java/documents) builds the model of a document from a definition and an item: an invoice, a confirmation, a list.
It belongs to [documents from the contract](https://github.com/de-braighter/declarative-hexagon/issues/34). The weave file names the documents of the resources, as shown below. No file is written yet.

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

The registry needs the aspect: `new DeclaredDocuments().aspect()`. [`Start`](../java/start/src/main/java/cloud/debraighter/hexagon/start/Start.java) adds it.
`DeclaredDocuments.model(path, item)` answers the model of an item. The example [invoices](../example/invoices) shows both, and [`DocumentsTest`](../java/examples/src/test/java/cloud/debraighter/hexagon/examples/DocumentsTest.java) runs it.

## One form, shared

The form of a definition and the model belong to [portloom's `doc`](https://github.com/de-braighter/portloom/tree/main/doc), which describes both as JSON Schema.
The model is a plain value of maps, lists, texts and numbers. A renderer for Word, Excel or PDF reads nothing else, in whatever language it is written.

portloom holds [96 cases](../java/documents/src/test/resources/portloom/cases.json): a definition with its data, and the model or the refusal that portloom answers.
[`ConformanceTest`](../java/documents/src/test/java/cloud/debraighter/hexagon/documents/ConformanceTest.java) runs them all. This module answers each alike, value for value and message for message.
The file is a copy of portloom's `doc/conformance/cases.json`. A new version of it is copied whole and never edited here.

## A document computes nothing

A definition reads paths and compares them. It has no arithmetic and no sum: `quantity * price` is refused with its place.
An amount is a matter of a [rule](rules.md), which computes it exactly and stores it with the item. The document shows it.
So a total on paper is the total that the application has decided, not a second calculation beside it.

An amount of the format `money` is shown with two decimals, rounded half up from its decimal form.

## Limits

- The Spring starter registers no documents yet, so a Spring application whose weave file names documents is refused at its start.
- No file is written yet and no route answers a document: the application holds the model, and a renderer is the next step of the issue above.
- The standard store holds texts, numbers and truth values only, so a resource of it has no list for a table. The check reads lists of a contract all the same, for a resource that another driven adapter holds.
- The text of a day and the grouping of a number follow the locale data of Java. A theme can name `group` and `decimal`, the signs of a number; without them these follow Java too. An independent comparison found that 9 of 55 locales group a four-digit amount in another way than portloom on Node.js does, such as `es` and `it`, so a document that both must write alike needs a locale that both know alike, such as `en`, `de` or `fr`.
- A label that is a whole number, such as a year, must stand in a list of `{Label: expression}`, since portloom refuses it in a map.
- The smallest number that a double holds, 5e-324, is written as 4.9e-324.
- Only the ISO form of a day is read, such as `2026-12-21`. A time after it is left out, and a day that no calendar holds is refused.
- A number of the item is read as a double, so more than 15 significant digits are not kept.
