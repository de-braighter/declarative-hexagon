# Shared cases of the page

These cases show that both builds draw the same view of an application for its page, and name the same problems of its `ui.yaml`.
Java's [`UiPages`](../../java/ui/src/main/java/cloud/debraighter/hexagon/ui/UiPages.java) is the oracle; [`node/ui`](../../node/ui/) is the Node.js build.
The browser files of the page lie once, in [`ui/`](../../ui/), and both builds serve them from there.

## What a case holds

`cases.json` holds the cases written by hand; `generated.json` holds 300 cases that `ui_cases.py` writes from the seed `20261225`.
A case names in `input`:

- `weave`, a weave file of the repository, whose folder the case copies;
- `ui`, the text of a `ui.yaml`, or `uiHex`, its bytes in hexadecimal where they are no UTF-8 text. With either, the copied weave file names it by `ui: ui.yaml`.

The cases by hand cover each example of [`example/`](../../example/) and two fixtures:
[`fixtures/baskets/`](fixtures/baskets/) holds lists of objects and entries, and [`fixtures/names/`](fixtures/names/) holds names beyond ASCII, decimals, a limit beyond `int` and columns of a table.
The generator varies titles, lists, labels, entries, references and pages of six weave files with names that exist and names that do not, values of every type, and odd texts.

## The answers

`answers/<name>.json` holds, for each case, the files that the page serves under `/ui/` and the problems, in the order the build names them.
`answers/<name>.app.json` holds the bytes of `/ui/app.json`, the view, where the case names no problem.
Java writes them: `mvn -B test -pl examples -Dtest=UiCasesTest -Dsurefire.failIfNoSpecifiedTests=false -Dconformance.write=true` in `java/`, after `mvn -B install -DskipTests`. Without the property, the test compares.
`node --test ui/test/cases.test.ts` in `node/` compares the Node.js build with them.
The view is written as Jackson writes it: a decimal keeps its form, such as `1E+2`.

## Settled edge cases

Each of these was decided once; both builds now answer it alike, and a case holds it.

- A `ui.yaml` must be UTF-8. A file that is not, also one of UTF-16, is `ui: the file cannot be read as YAML`; a file that cannot be read at all is `ui: the file cannot be read`. Both words replace the messages of Jackson.
- A tag, such as `!!str`, and a line broken by U+0085, U+2028 or U+2029 refuse the file as unreadable. YAML 1.1, which Java reads, and YAML 1.2, which Node.js reads, read them apart.
- The signs of the whole text are judged first, also in comments and in later documents: a sign outside YAML's printable set, a tab, a CR without LF, a directive line (`%`) and a line `...` refuse the file. The readers of YAML read these apart, and SnakeYAML judges a sign only where it has buffered it. Java's `UiSigns` and Node's `ui-signs.ts` hold the rule.
- An alias as a key refuses the file, as Jackson refuses it. Lists and objects nested deeper than 1,000, the root counted, refuse it too, as Jackson's limits of a stream do.
- Only the first document of the file counts, as Jackson reads one tree and stops.
- A file without content, or of comments alone, holds no differences.
- A member whose name starts with `#` is not judged by `additionalProperties`, as networknt 1.5.9 skips it.
- The words of a name start with its first code point in capitals, by `Locale.ROOT`, so `ß` becomes `SS`. Java used the default locale and one UTF-16 unit before.
- The limit of a list is the contract's `maximum` read as Java's `int`, truncated and cut to its low 32 bits, then at most 20.
- The problems of the schema of `ui.yaml` use networknt's words and paths, such as `$.pages['/orders']`.

## What the cases do not claim

- How the browser files behave: `UiTest` and `PageScenariosTest` judge them, against Java only until the Node.js build serves the page.
- `/ui/person.json`, the answers over HTTP and another page by `--page`: they come with the next step of the slice.
- Case mapping beyond the Unicode version that both platforms share: Java 21 knows Unicode 15, Node.js 24 Unicode 17, so a name with a letter cased only since then, such as U+A7DB, gets other words. No case holds such a name.
