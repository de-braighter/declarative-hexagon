# The page

The module [`ui`](../java/ui) draws an application for a person; its browser files lie in [`ui/`](../ui/), where the Node.js build [`node/ui`](../node/ui/) reads them too. It reads what is there anyway: the contract says which resources, fields and limits there are, the weave file says which action is allowed in which state. So an application has a page before anybody has written one.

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
| Only `POST /things` | The form for a new item at once, and again after it is saved |

A list of objects, such as the lines of an order, has a group of fields for each entry, with buttons to add and to remove one. The keyboard is enough: a new entry has the focus at its first field, and a refusal leads to the field in the entry that it is about.

After a new item is saved, the page opens it. If the answer to the `POST` holds a `readOnly` value that the item does not have when it is read again, such as a code that is told once, the page shows that value first and stays until the person goes on. Where the person cannot read the item, it shows every `readOnly` value of the answer but the id.

The page checks nothing itself. What the application refuses stands at the field it is about, whether the contract or a rule has refused it.

If the contract [asks for roles](../README.md#who-may-do-what), the page offers a person only what this person may do. It hears that from the application, without the names of the roles, and the application decides again with every request. Whoever is not signed in finds the way to the sign-in, and back to the same place. When a sign-in ends in the middle of a form, the input stays.

If the contract declares `ETag` and `If-Match`, the page sends back the version that it has shown. When somebody else was faster, the input stays, and a button loads the latest state.

## What should be different

The weave file names a second file with `ui: ui.yaml`. It follows the same idea: an empty entry means that everything is default, and only the difference is written.

```yaml
title: Einkauf
language: de-CH
words: { Save: Speichern, New: Neu, "New: {item}": "Neu: {item}", "Yes": Ja, "No": Nein }
look: { style: look.css, logo: logo.svg }
parts:
  order-way: parts/order-way.js
start:
  title: Übersicht
  show:
    - { count: /orders, where: { status: OPEN }, label: Offene Bestellungen }
    - { list: /orders, where: { status: OPEN, sort: -amount } }
texts:
  /help: { title: Hilfe, text: help.md }
pages:
  /orders:
    item: Bestellung
    parts: [order-way]
    lists: [ { list: /order-changes, by: order, where: { sort: -at }, label: Verlauf } ]
    list: [title, customerId, amount, status]
    sections:
      - { title: Order, fields: [title, customerId, amount, status] }
    fields:
      customerId: { from: /customers, show: name }
      amount: { label: Amount in CHF, decimals: 2 }
      status: { values: { OPEN: Offen, REJECTED: Abgelehnt }, tones: { OPEN: info, REJECTED: danger } }
      express: { when: { delivery: [FAST] } }
    actions:
      reject: { label: Turn down, confirm: "Turn this order down?" }
  /customers: { menu: false }
  /order-changes: { menu: false }
```

| Entry | Meaning |
| :--- | :--- |
| `title` | The name of the application or of a page |
| `item` | The words for one item of a page. Default: the name of the resource |
| `language` | The language of the page's words, as a tag such as `de-CH`. Default: English |
| `words` | The page's own words in other words, by their English words, such as `Save: Speichern`. The [schema](../schema/ui.schema.json) names every word there is. A `{name}` stands for what the page puts in; a word may leave it out, but name no other. In YAML, `Yes` and `No` must stand in quotes, or they become true and false. The application's own answers, such as its problems, keep their words |
| `pages` | The resources in the order of the menu. What is not named follows after them |
| `start` | The page that the application opens on, first in the menu: counts and lists of resources, each narrowed by values of its search under `where`. Only a list that the contract offers; a count only where the contract declares `X-Total-Count`; a choice only with a value that the contract names. A person sees only what this person may list |
| `look` | The look of the application's own: a style sheet `style` that the page reads after its own, and a `logo` (SVG, PNG or WebP) beside its name. A style can set the page's colours, such as `--accent` |
| `parts` | Parts of the application's own by the name of their custom element, such as `order-way`: each a JavaScript module that defines the element. A page names under `parts` those that an item shows, after its values; the element gets the properties `item`, `page` and `app`. A part only shows; the application decides |
| `texts` | Pages of text by their path, after the pages of the resources. Each reads a Markdown file beside `ui.yaml`, of at most 64 KiB of UTF-8: headings with `#`, points with `-`, and paragraphs. Nothing else of Markdown, and no HTML |
| `list` | The properties that the list shows, in this order |
| `label` | The words for a field, an input or an action |
| `confirm` | The question that the page asks before an action. Without it, an action without inputs runs at the first click. For an [action with several items](store.md#an-action-with-several-items) their number stands behind it |
| `menu` | `false` leaves the page out of the menu. Its address stays valid, and a field with `from` still leads there, so this protects nothing: [roles](../README.md#who-may-do-what) decide who may do what |
| `entry` | The words for one entry of a list of objects. Default: the name of its schema |
| `fields` below a field | The differences of the values in an entry, by name |
| `from`, `show` | The property holds the id of an item of another resource. A person chooses it by the property `show` |
| `sections` | Groups of the fields of an item, each with a title. A field that no section names follows after them |
| `lists` | Lists of other resources that an item shows below itself, such as its [history](store.md#the-history-of-an-item) or its [files](#files-of-an-item). `by` names the search of the other list that takes the id of the item, and `where` gives values for others, as on the start page. A person sees only what this person may list |
| `tones` | A badge for each value of a choice: `neutral`, `info`, `success`, `warning` or `danger`. Only a value that the contract names may have one |
| `values` | Words for the values of a choice, by the value. Only a value that the contract names may have them, and one without words shows as it is. The page shows the words in lists, items, forms and the search, and still sends the value |
| `decimals` | The least number of decimal places that the page shows for a number, from 0 to 18. The page then groups the digits and writes the point as `language` does. It never rounds: a number with more places shows them all. In a form a person types the number plainly |
| `when` | The field of an item shows only while another choice of the item holds one of these values. It changes what the page shows, not what the application accepts; a hidden field goes back as it is |

### Files of an item

An entry of `lists` that leads to a resource of [files](store.md#files-of-an-item) shows cards in place of a table, if its `by` is the property of the item:

```yaml
pages:
  /bills: { lists: [ { list: /bill-files, by: bill, label: Photos and receipts } ] }
  /bill-files: { menu: false }
```

A person adds one or several files at once, from a phone also straight from the camera. Each card shows a preview of a JPEG, PNG or WebP, the name, the size and the time, with buttons to download and to delete the file. What a person types into the form of the item in the meantime stays.

The browser makes photos smaller before it sends them, to at most 2048 points on the longer side, and removes what the camera has written into them, such as the place. Only a PNG of at most 1 MB stays as it is. A photo then goes out as JPEG if the contract takes `image/jpeg`.

The page sends only what `files` names, so another property of the file must be optional. Files are added at their item only: the page of the files itself has no form for a new one.

The [schema](../schema/ui.schema.json) describes the format. The file must be UTF-8; a file that is not is reported as `ui: the file cannot be read as YAML`, and so is a tag such as `!!str`, which YAML 1.1 and 1.2 read apart. A name that the contract does not know is reported at the start, or without a start by `Start --check weave.yaml`. The format belongs to this project and to no drawing.

## An application made of parts

An application of several [parts](../README.md#applications-as-parts) has one page at `/ui/`, with the resources of all of them in one menu. Each part may have a `ui.yaml` of its own beside its weave file.

- The outermost weave file speaks for the whole: its `ui.yaml` gives the title, the language, the words, the look and the start page. Without a contract and without a title, the name of its folder is the title.
- A weave file that only wraps one part has nothing to show: no resource over HTTP and no `ui.yaml`. Then the part speaks for the whole, and its page is the same as without the wrapper.
- Every other part adds its own: the pages of its resources, its `texts` and its `parts`, each with the place of the part before its path, such as `/library/help`. Its title, language, words, look and start page count only when it runs by itself or in a wrapper.
- A `ui.yaml` names the resources of its own contract only, so the outermost one cannot put a list of a part on its start page yet.
- Two parts may bring an element of the same name only if both files are equal, because a browser takes a name once. Two pages of text, or a text and a resource, must not have the same path. Both mistakes are reported at the start.

## Another page

Whoever does not like this page brings another one. `Start` serves the files of a folder at `/ui/` in its place:

```sh
Start weave.yaml --page my-page
```

The Node.js build takes the same flag: `node node/start/src/main.ts --weave weave.yaml --page my-page`, and refuses a folder for the same reasons. An application in code writes `UiPages.aspect(Path.of("my-page"))` instead of `UiPages.aspect()`. Nothing else changes, neither the contract nor `weave.yaml` nor `ui.yaml`, and no file of the application can name a page. The choice belongs to whoever starts it.

The page reads two files that the application serves beside its own, and [one schema](../schema/view.schema.json) describes both:

| File | What it says |
| :--- | :--- |
| `/ui/app.json` | The view: titles, fields, lists, searches and actions, with the differences of `ui.yaml` already in it |
| `/ui/person.json` | Who has the page open, what this person may do, and which [properties](store.md#properties-that-not-everybody-sees) this person does not see |

Everything else is a request to the resources of the contract, with the answers that any client gets. If the page keeps the addresses of this one, `#/orders`, `#/orders/+` and `#/orders/{id}`, links to it stay valid. The scenarios of the examples run on another page too, as long as it uses these addresses and the words of this page: `CHROME=… PAGE=/path/to/my-page mvn test -pl examples -am -Dtest=PageScenariosTest -Dsurefire.failIfNoSpecifiedTests=false`, with the whole path of the folder; `PageScenariosNodeTest` runs them on the page that the Node.js build serves. They find everything by role and name.

- The page acts as the person who has it open, so whoever starts the application must trust it.
- The folder holds an `index.html` and nothing that is not part of a page. A link, a hidden file or an unknown ending is refused at the start, because everybody can read what is served.
- The files are read once at the start.
- The same rules hold as for this page: scripts, styles, images and fonts come from the folder as files of their own, and nothing is loaded from elsewhere.

## What reaches the browser

The browser gets a view that is made for it, not the files. Tables, columns, hooks, rules and their context stay in the application. The page loads nothing from elsewhere, and no other page can frame it.

## Limits

- The page itself is public: it holds the words of the contract, but no data. Nobody should find a secret in a field name.
- The page speaks English. The words of fields, actions and titles can be in any language.
- It has fields for text, numbers, yes or no, dates and choices, and for lists of objects that hold only these. Any other list or object inside an item is shown, but cannot be entered. The page sends it back as it was when somebody saves the item, and a page of your own has to do the same. That holds for a field too that nobody has changed. Only what the contract no longer knows inside a closed entry (`additionalProperties: false`) is left out, because the application would refuse it.
- Long numbers stay exact, whether they were there or somebody types them. A browser from before 2025 would round them, so the page saves no item there that holds one.
- `ui.yaml` knows the words and the look of the page, parts of one's own, a start page, pages of text, sections, tones, words for the values of a choice, decimal places and conditions of display, but no free layout and no condition that decides anything. An application that needs more has outgrown this page and brings its own.
- The slim Spring application serves the page if the module is on its classpath. The readable code has none; the generator reports `ui` in the weave file.
