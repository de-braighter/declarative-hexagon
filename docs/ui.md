# The page

The module [`ui`](../java/ui) draws an application for a person. It reads what is there anyway: the contract says which resources, fields and limits there are, the weave file says which action is allowed in which state. So an application has a page before anybody has written one.

```sh
mvn compile exec:java -pl examples -am   # in java/, then open http://localhost:8080/ui/
```

| The contract says | The page shows |
| :--- | :--- |
| `GET /things` | A list. With `limit` and `offset` it has pages, and every other parameter is a search field |
| `POST /things` | A form for a new item |
| `GET`, `PUT`, `DELETE /things/{id}` | One item, a form to change it, a button to delete it |
| `POST /things/{id}/approve` | A button, as long as the state allows it. A request body becomes a form |
| Only `POST` and `GET /things/{id}` | The form for a new item, and a field to open one by its id |

The page checks nothing itself. What the application refuses stands at the field it is about, whether the contract or a rule has refused it.

If the contract [asks for roles](../README.md#who-may-do-what), the page offers a person only what this person may do. It hears that from the application, without the names of the roles, and the application decides again with every request. Whoever is not signed in finds the way to the sign-in, and back to the same place. When a sign-in ends in the middle of a form, the input stays.

If the contract declares `ETag` and `If-Match`, the page sends back the version that it has shown. When somebody else was faster, the input stays, and a button loads the latest state.

## What should be different

The weave file names a second file with `ui: ui.yaml`. It follows the same idea: an empty entry means that everything is default, and only the difference is written.

```yaml
title: Purchasing
pages:
  /orders:
    list: [title, customerId, amount, status]
    fields:
      customerId: { from: /customers, show: name }
      amount: { label: Amount in CHF }
    actions:
      reject: { label: Turn down }
  /customers: {}
```

| Entry | Meaning |
| :--- | :--- |
| `title` | The name of the application or of a page |
| `pages` | The resources in the order of the menu. What is not named follows after them |
| `list` | The properties that the list shows, in this order |
| `label` | The words for a field, an input or an action |
| `from`, `show` | The property holds the id of an item of another resource. A person chooses it by the property `show` |

The [schema](../schema/ui.schema.json) describes the format. A name that the contract does not know is reported at the start, or without a start by `Start --check weave.yaml`. The format belongs to this project and to no drawing: another page can read the same file.

## What reaches the browser

The browser gets a view that is made for it, not the files. Tables, columns, hooks, rules and their context stay in the application. The page loads nothing from elsewhere, and no other page can frame it.

## Limits

- The page itself is public: it holds the words of the contract, but no data. Nobody should find a secret in a field name.
- The page speaks English. The words of fields, actions and titles can be in any language.
- It has fields for text, numbers, yes or no, dates and choices. A list or an object inside an item is shown, but cannot be entered.
- Whole numbers beyond 2^53 are refused in a form, since a browser cannot keep them exactly.
- `ui.yaml` knows no layouts and no conditions. An application that needs them has outgrown this page and brings its own.
- The slim Spring application serves the page if the module is on its classpath. The readable code has none; the generator reports `ui` in the weave file.
