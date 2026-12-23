# Documents

The module [`documents`](../java/documents) builds the model of a document from a definition and an item: an invoice, a confirmation, a list.
It is the first step of [documents from the contract](https://github.com/de-braighter/declarative-hexagon/issues/34). It binds nothing to the weave file yet and writes no file.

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

- No file is written yet, and the weave file knows no documents. The issue above names both as the next steps.
- The text of a day and the grouping of a number follow the locale data of Java. A theme can name `group` and `decimal`, the signs of a number; without them these follow Java too. An independent comparison found that 9 of 55 locales group a four-digit amount in another way than portloom on Node.js does, such as `es` and `it`, so a document that both must write alike needs a locale that both know alike, such as `en`, `de` or `fr`.
- A label that is a whole number, such as a year, must stand in a list of `{Label: expression}`, since portloom refuses it in a map.
- The smallest number that a double holds, 5e-324, is written as 4.9e-324.
- Only the ISO form of a day is read, such as `2026-12-21`. A time after it is left out, and a day that no calendar holds is refused.
- A number of the item is read as a double, so more than 15 significant digits are not kept.
