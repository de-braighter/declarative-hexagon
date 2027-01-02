# Shared cases of the page

These cases show that both builds draw the same view of an application for its page, and name the same problems of its `ui.yaml`.
Java's [`UiPages`](../../java/ui/src/main/java/cloud/debraighter/hexagon/ui/UiPages.java) is the oracle; [`node/ui`](../../node/ui/) is the Node.js build.
The browser files of the page lie once, in [`ui/`](../../ui/), and both builds serve them from there.

## What a case holds

`cases.json` holds the cases written by hand; `generated.json` holds 300 cases that `ui_cases.py` writes from the seed `20261225`, `layout.json` 200 cases of sections, tones and conditions of display that `layout_cases.py` writes from the same seed, and `words.json` 100 cases of languages and words that `words_cases.py` writes from it too.
A case names in `input`:

- `weave`, a weave file of the repository, whose folder the case copies;
- `ui`, the text of a `ui.yaml`, or `uiHex`, its bytes in hexadecimal where they are no UTF-8 text. With either, the copied weave file names it by `ui: ui.yaml`.

The cases by hand cover each example of [`example/`](../../example/) and two fixtures:
[`fixtures/baskets/`](fixtures/baskets/) holds lists of objects and entries, [`fixtures/names/`](fixtures/names/) holds names beyond ASCII, decimals, a limit beyond `int` and columns of a table, and [`fixtures/orders/`](fixtures/orders/) is the example of orders without its `ui.yaml`, so a case can give its own.
The generator varies titles, lists, labels, entries, references and pages of six weave files with names that exist and names that do not, values of every type, and odd texts.

## The answers

`answers/<name>.json` holds, for each case, the files that the page serves under `/ui/` and the problems, in the order the build names them.
`answers/<name>.app.json` holds the bytes of `/ui/app.json`, the view, where the case names no problem.
Java writes them: `mvn -B test -pl examples -Dtest=UiCasesTest -Dsurefire.failIfNoSpecifiedTests=false -Dconformance.write=true` in `java/`, after `mvn -B install -DskipTests`. Without the property, the test compares.
`node --test ui/test/cases.test.ts` in `node/` compares the Node.js build with them.
The view is written as Jackson writes it: a decimal keeps its form, such as `1E+2`.

## Another page

`folders.json` holds the cases of another page, as `--page <folder>` gives it: each case names the entries of a folder `page`, a text, bytes in `hex`, a `link` as written or an empty `folder`, beside a file `outside.txt` and a folder `elsewhere`. `given` names the folder as the start is given it, from the folder around them; it is `page` without it.
`answers/folder-<name>.json` holds the files that the page serves, each with its type and the SHA-256 of its content, or the problem that refuses the folder, with the folder written as `<folder>` and the folder around it as `<around>`.
Java's `UiFoldersTest` writes and compares them, and `node --test ui/test/folders.test.ts` compares the Node.js build.

## Settled edge cases

Each of these was decided once; both builds now answer it alike, and a case holds it.

- A `ui.yaml` must be UTF-8. A file that is not, also one of UTF-16, is `ui: the file cannot be read as YAML`; a file that cannot be read at all is `ui: the file cannot be read`. Both words replace the messages of Jackson.
- A tag, such as `!!str`, the plain `!` or `!<!>`, and a line broken by U+0085, U+2028 or U+2029 refuse the file as unreadable. YAML 1.1, which Java reads, and YAML 1.2, which Node.js reads, read them apart.
- The signs of the whole text are judged first, also in comments and in later documents: a sign outside YAML's printable set, a tab, a CR without LF, a directive line (`%`) and a line `...` refuse the file. The readers of YAML read these apart, and SnakeYAML judges a sign only where it has buffered it. Java's `UiSigns` and Node's `ui-signs.ts` hold the rule.
- An alias as a key refuses the file, as Jackson refuses it. Lists and objects nested deeper than 1,000, the root counted, refuse it too, as Jackson's limits of a stream do.
- Only the first document of the file counts, as Jackson reads one tree and stops.
- A file without content, or of comments alone, holds no differences.
- A member whose name starts with `#` is not judged by `additionalProperties`, as networknt 1.5.9 skips it.
- The words of a name start with its first code point in capitals, by `Locale.ROOT`, so `ß` becomes `SS`. Java used the default locale and one UTF-16 unit before.
- The limit of a list is the contract's `maximum` read as Java's `int`, truncated and cut to its low 32 bits, then at most 20.
- The problems of the schema of `ui.yaml` use networknt's words and paths, such as `$.pages['/orders']`.
- The files of another page are judged in the order of their names, as `String.compareTo` orders them, so the first refused is the same on every platform. Before, Java judged them in the order of the file system.
- A name without a dot has no ending, so a file named `html` is no file of a page. Before, Java took the whole name as its ending.
- A folder is named in a problem as Java's `Path` writes it, without a repeated slash or one at the end. A path that is no folder, or that is not there, is `<folder> is no folder` in both builds; before, Java threw.
- A link is refused before anything else is asked of it, also one that leads nowhere, and so is what is neither a folder nor a regular file. Before, Java threw on a broken link and would have read a pipe.

- A section, a tone or a condition of display whose form the schema refuses is left out of the view and judged no further; the schema's words name it.
- A field stands in one section only. The id has no field, so a section that names it is refused like an unknown name.
- Only a property whose schema holds `enum` has tones or is the other field of `when`, and only a text among its values counts. A `when` stands only at a field of an item, not in an entry of a list or an input of an action.
- `values` follows the rules of `tones`: only a choice has them, and only a text among its values counts. Words for a value that the contract does not know, or that are no text, are left out of the view. A search that is named like the property gets the words of the values that it takes too; a mistake is named once, at the property.
- `decimals` counts only as a whole number from 0 to 18, also written as `2.0`, at a property of type `integer` or `number`; at any other type it is a problem. A search gets none.
- A word names only the `{name}` that its English words put in, as `[a-z]+` writes a name; any other is a problem, and the word goes into the view all the same. A word whose form the schema refuses is left out.
- The labels of a search, `Search` and `Sort by`, are words of the page, which the application puts into the view in the words of `ui.yaml`.

- An entry of the start page names `count` or `list`, and one of them only. A search of `where` is one that the list knows, never `limit` or `offset`; only a value of a text counts, and a choice takes only a value that the contract names. A wrong entry or value is left out of the view.
- An entry of `lists` below a page names a `list` and the search `by` that takes the id of the item. Its problems are those of an entry of the start page, and one with a wrong `list` or `by` is left out of the view. Members of a wrong form are told by the schema alone.
- `files` of a page names the properties of a resource of files, each by its word in the weave file, and `maxBytes`.
- A text is read from beside `ui.yaml`: never through a link, at most 65,536 bytes, strictly UTF-8, kept as it is, line ends too. Its path is none of the contract's. A case may name files beside `ui.yaml` under `files`, `filesHex` and `links`, which both harnesses write.

- Every file that `ui.yaml` names lies below its folder, never behind a link: a text of at most 65,536 bytes, a style, a logo or a part of at most 1,048,576 bytes. Both builds read them through one reader each, Java's `BesideFile` and Node's `beside-file.ts`, so the case of a text that is too large stands for the others too. The page serves a style, a logo and a part below `/ui/own/`, by the type of its ending; an answer tells each such file by its type and size under `own`.
- `menu` counts only as `false`, and `confirm` only as a text; any other form is left out of the view.
- The name of a part is that of a custom element, and HTML keeps eight names with a hyphen for itself, such as `font-face`, which both builds refuse. A page may name only a part that `ui.yaml` names under `parts`.

## What the cases do not claim

- How the browser files behave: `UiTest` and `PageScenariosTest` judge them against Java, and `PageScenariosNodeTest` runs the same scenarios on the page that the Node.js build serves.
- The answers over HTTP, `/ui/person.json` among them: the cases of [`conformance/http`](../http/) hold them.
- An entry that changes between its check and its read, such as a file replaced by a link, is read as it then is, in both builds.
- Names of files beyond ASCII: Java reads them in the encoding of the platform's locale, which may be ASCII alone.
- Case mapping beyond the Unicode version that both platforms share: Java 21 knows Unicode 15, Node.js 24 Unicode 17, so a name with a letter cased only since then, such as U+A7DB, gets other words. No case holds such a name.
