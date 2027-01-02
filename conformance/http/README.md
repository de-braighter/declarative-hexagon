# Cases of HTTP

Every build must answer the same requests to a woven resource with the same status, headers and body.

`cases.json` names each case, the weave file it starts, from the root of the repository, and the requests it sends in order. `javaCommit` names the commit of the Java build the answers were taken from.
`answers/<name>.json` holds, for each request, the status, the headers `Content-Type`, `Allow`, `X-Total-Count`, `Cache-Control`, `WWW-Authenticate`, `Location`, `Content-Security-Policy`, `Content-Disposition` and `Vary`, and the body as its raw text. The body of a file of Word or Excel is the name of its main part, since [`../documents/office-cases.json`](../documents/office-cases.json) holds what such a file must show.

## The form of a request

- `method`, `path`, and optionally `headers` and `body`, a text sent as UTF-8, so a case can send what is no JSON. With `"hex": true` the body is bytes in hex, which need not be UTF-8.
- `raw` instead holds the whole request as text, written to a socket byte by byte, for what Java's HTTP client refuses to send, such as two Host headers or a target in absolute form. `{host}` stands for the host and port of the application.
- `persons` names a file of invented persons, as `--persons` gives it to the start, so the application has a sign-in. `{key}` in a header stands for the key that the start prints.
- `"mcp": true` starts the application with the door for agents at `/mcp`, as `--mcp` does in Node.js.
- A case with `"refused": true` sends nothing: the application must not start. Its answer names the problems of the start, sorted, without the path of the weave file. A file that the start cannot take, such as a file of persons, is named by its path in the repository.
- `{n}` in a path or a body stands for the id of the answer of the n-th request that answered 201, counted from 1. Ids are chosen by the server, so in a recorded body each id is written as `{n}` too.
- `"words": false` leaves out the words of a problem, `detail` and each `errors[].message`, and compares only the status, the property, its place `at` and the form. Two validators of JSON Schema word a mistake differently. In an answer of the door for agents it is the structured content that is compared, and its text, which repeats it, is left out. Without it, every word must agree.
- Where two rows tie in the order of a list, their order depends on their ids, which differ per run; a case must then sort, page or limit so that no tie shows.

## What the cases hold

The fixture `fixtures/notes/` declares one resource with a text, an integer, a decimal, a boolean and a date, and every list parameter: `q`, `sort`, `limit`, `offset` and a filter per property.
The cases hold CRUD, read-only members, the order of members, mistakes of the schema, the place of each mistake, bodies that are no JSON object, numbers at Jackson's limit of 1000 digits and beyond a long, methods and `Allow`, paths with escapes, the decoding of a query as `java.net.URLDecoder` reads it, filters, search, sort and paging, the check of the origin, and texts with controls, emoji and lone surrogates.
The fixture `fixtures/actions/` declares actions guarded by If-Match, with a required and an optional input, and rules before a create and an update, with and without a refusal; the case `actions` moves an item through its states and tries each answer on the way.
The cases `managed-…`, which `managed_cases.py` writes, ask rules that read the stored item, give values of it, or stand before an action. `fixtures/managed/` declares orders whose total follows from their lines, with every digit, and notes whose values come from two rules; the case `managed-renewal` runs the composed rules of `example/renewal`.
The fixture `fixtures/references/` lets a person name a manager and a delivery three persons; the cases `references-…` write, change and move items that name others, and delete those that are named.
The fixture `fixtures/asking/` has rules that ask other items: a booking counts those of the same room and time, and a withdrawal adds up what came in and went out. The cases `asking-…` write, change and move items while the others change.
The fixture `fixtures/totals/` has customers with sums and counts of their invoices, and projects with those of their hours and of projects of the same name. The cases `totals-…` read them alone, in lists and after an action, and hold that an `ETag` stays when only a total changes.
The fixture `fixtures/numbers/` has bills that get an entry when they are made and a number of the year when they are sent, and offers that get theirs at once. The cases `numbers-action` and `numbers-create` hold that a refused write uses no number, that each year has a row of its own, and that a number stays with its item and is not given again.
The fixture `fixtures/groups/` has bills and three resources that show them in groups: by month and customer, by quarter and a truth value, and by year and a whole number. The case `groups` holds how groups are named, found, sorted and read, which conditions count, and that missing values form a group of their own.
The fixture `fixtures/due/` has bills that are reminded and warned by themselves, and offers that end before their date. It has no case here, since what is due depends on the day; the tests of each build set a clock, and a [case of SQL](../sql/README.md) takes dates that lie far away.
The fixture `fixtures/own/` has hours that belong to whoever makes them, tasks that are assigned, sums of one's own hours and notes that nobody sees but their writer. The cases `own-made` and `own-assigned` hold what a person and a lead find, change, hand over and never see; `CasesInPostgresTest` runs them in both builds on a database too.
The fixture `fixtures/seen/` has jobs whose price, note and phone not everybody sees, and prices that are open to all except for what they say. The cases `seen-…` hold that answers lack these properties, that nobody writes, finds or sorts by what this person does not see, that a change keeps it, and what a page learns of it; `CasesInPostgresTest` runs them too.
The fixture `fixtures/together/` has bills that are sent together, by a lead only, and tasks of their own that are closed together. The cases `together-…` hold that all items change or none, with the numbers that they get, what the body must say, who may do it, and what a page learns of it; `CasesInPostgresTest` runs them too.
The fixture `fixtures/dates/` has hires whose rule counts the days, checks their order and stores until when they are to be paid. The case `dates` writes them over the end of a month and a leap day, and asks for a date that no contract can hold.
The cases `pages…` ask for the page under `/ui/`: its files, a method that a page does not take, the way to `/ui/` from `/ui`, paths beside a file, and `person.json` without a sign-in, with one and with actions. The fixtures `fixtures/pages/` hold starts that are refused for the page: a resource at `/ui`, a part at `/ui`, a part whose `ui.yaml` names a resource that its contract lacks, and a `ui.yaml` that names a resource the contract lacks. A resource below `/ui`, such as `/ui/panels`, takes no file of the page, so the application starts. The fixture `fixtures/pages/hidden/` hides one call, one action and a whole path, which `person.json` leaves out.
The cases `parts-…` ask an application made of parts for its page and its sign-in. `parts-page-unwrapped` and `parts-page-wrapped` give the same answers, since a file that only wraps a part leaves everything to it. `parts-page-several` puts two parts with a `ui.yaml` each into the page of a third file, and hides a call of one part. The others are refused: a part that asks for a person where nobody signs in, two different elements of one name, a text at the path of a resource, and a part without a place whose resource stands where the page or the sign-in is.
The cases `mcp-…`, which `mcp_cases.py` writes, ask the door for agents: messages that are no JSON or no JSON-RPC, the headers of MCP and its versions, the arguments of each kind of tool, numbers as list parameters, methods other than POST, and the header Authorization of an agent in many forms. `fixtures/mcp/taken/` puts a resource at `/mcp`, so the start with the door is refused.
The fixture `fixtures/formats/` names one property per format of a string; `formats_cases.py` writes it and 545 probes, one case `formats-<property>` per format, each probe chosen to try one branch of the Java code that judges it.

## Answers that the cases settled

- An If-Match that names an old version, or an item that is not there, answers 412 or 404 before a rule is asked: the revision is pinned first, as Java's `Part.latest` does before the hooks.

- `minLength` and `maxLength` count code points, as JSON Schema states: three emoji fit a `maxLength` of 3, though Java holds them as six UTF-16 units, and an `e` with a combining accent counts two. The case `text-lengths` on [`fixtures/lengths/`](fixtures/lengths/openapi.yaml) holds it.
- A body that is no UTF-8 is no JSON, whatever charset its type names: both builds answer 400. Before, Java took the overlong C0 AF as a slash and made F4 90 80 80 into two lone surrogates.
- A number whose exponent no int holds, such as `1e9999999999`, is no JSON either, as one of more than 1000 digits is. Before, Java answered 500.
- The bounds of a number, `minimum`, `maximum`, the exclusive ones and `multipleOf`, are judged on every digit, so `-1e-400` is below a minimum of 0, and an integer has the bounds of a long where the contract sets none. A decimal given for an integer is refused for its type; against a bound that is a long it is cut toward zero first, as networknt does, so `50.0000000000000000001` names no maximum of 50. This holds for the parameters of a list too, also asked by an agent.
- A whole number that no double holds, such as `9007199254740993.0` or a bound of 9223372036854775807, keeps every digit in both builds.
- A target that java.net.URI refuses gets the JDK's own page of HTML, and so does a request with two Host headers, or one of HTTP/1.1 without any.
- Every format judges as networknt 1.5.9 does, through the code it calls: ethlo ITU 1.14.0 for `date-time`, `java.net.URI` for `uri` and `uri-reference`, and Apache's `EmailValidator` with its lists of top-level domains for `email`. So `2016-12-31T23:59:60` is a date-time without an offset, `2024-02-29T10:00:00Zxyz` is one too, `a@b.c` is no email, and `http://` is a URI. The Node.js build ports that code in `node/rest/src/formats/`, and `node/rest/test/formats.test.ts` judges the probes there too.
- The formats `alpha`, `alphanumeric`, `color`, `ip-address`, `phone`, `style` and `utc-millisec` stand in no draft of JSON Schema, but networknt asserts them, so both builds do. `int32` and `byte` it ignores, so both builds do.

- A domain of an email beyond ASCII is converted by IDNA 2003 with the tables of Unicode 3.2 in both builds. The Node.js build reads the tables that `idn/WriteIdnTables.java` learns from Java's `IDN`, kept in `node/rest/src/formats/idn-tables.txt`: the signs refused in any label, such as `ẞ`, and the bidi classes, so a Hebrew label that ends in a vowel mark is no domain in either. It folds a sign as the lower case of its upper case, but for the dotless `ı` and five ideographs whose decomposition Unicode corrected after 3.2. Every code point alone, and 700,000 random domains, convert alike. A label of more than 1,000 signs, which `IDN` throws for, is no domain in Java now too.
- No check of a format takes time that grows faster than its text, and none recurses per sign. networknt's patterns for `style`, `utc-millisec` and the split of an email at its `@` took time that grows with the square of a text, about 10 seconds for 50,000 signs in Java. Those for `hostname`, `json-pointer`, `relative-json-pointer`, `uri-template` and `color` overflowed Java's stack from about 1,600 signs, so the request got no answer. Both builds judge these by scans instead. `LinearFormatsTest` and the tests of `node/rest` compare each scan with its pattern on every short text, and the probes of 5,000 signs here judge in both.

- The invented persons of `--persons` are read alike: each line names a person and a list of texts. A text alone, a boolean such as `yes`, a number, an alias, a list in a list or an empty file stops the start with one message in both builds, and a file that is no YAML, or names a person twice, with another. Before, Java took `Lea: [1]` as the role 1 and `Lea:` as a person without a list.
- A YAML file is read up to the end of its first document, as Jackson reads one tree and stops, so what follows a `---` is never read, even where it is broken. A key that is a list or a mapping makes the file unreadable in both builds.
- With a sign-in, the problems of the sign-in, such as a resource on its path, are named only once the weave file and its contract read without a problem of their own, as in Java.
- An Origin that `java.net.URI` refuses, such as `http://host/a b`, names no site, so a change with a cookie is refused, in Node.js too.
- A page answers only GET and HEAD, with 405 and `Allow: GET, HEAD` to every other method that the HTTP parser of Node.js reads (see below), before a part or a resource is asked. `/ui` leads to `ui/` by 308, relative to itself, and `/ui//`, `/UI/` or `/ui/person.json/` are no file.
- `person.json` leaves out a call that the application hides, so the page offers no button whose press is always refused (issue 127, stibe's decision of 2026-12-25). Before, both builds listed it.
- The page and the sign-in belong to the whole application, and its parts have both. The first file speaks for the whole, and a file that only wraps one part is left out. Each part adds its pages, texts and elements, whose files lie in `/ui/own-<part>/`. Before, both builds refused a `ui.yaml` and a person in a part.
- A sign that stands alone of a pair of UTF-16 is written as `?` in the page where somebody chooses who to be, as Java's encoder of UTF-8 writes it.
- The roles of a person keep the order of the file in the page where somebody chooses who to be. Before, Java ordered them by their hashes.

- A tab in the value of a header is a space, as the JDK's server reads it, so `Bearer<tab>key.Sam` names Sam in both builds.
- An action must not have the name of a CRUD operation, such as `create`: both builds refuse to start, since a hook and a tool of that name would mean two things. Before, Java took it and Node.js mixed the two.
- A name of a member that holds more than 50,000 signs, or half of a pair of surrogates alone, such as `\ud800`, is no JSON, as Jackson 2.22 reads it, in a body of REST and to an agent. A lone surrogate in a value is read as it is.
- The header Mcp-Name in Base64 is read as Java's `new String` of its bytes: a leading BOM stays, so it names no tool, and an encoded surrogate is one U+FFFD. The text beside the structured content holds a surrogate as it is, as `writeValueAsString` writes it, and the answer escapes it once.
- To an agent, a message that is no UTF-8, or holds a number whose exponent no int holds, is no JSON: both builds answer -32700. Before, Java read UTF-16 as JSON and answered 500 to `1e9999999999`.

## What the cases leave out

- Hooks of handwritten code, judged by the suites of the shop and of the tasks, and an archive of decisions, which the Node.js build does not keep yet.
- Parts under `at`, a store in SQL and messages, which their own cases and suites judge.
- The bodies of the browser files: a HEAD shows that they are served, and `PageScenariosNodeTest` runs the scenarios on the page that the Node.js build serves. `person.json` of a signed-in person is judged there too.
- A sign-in once a person is chosen: the key and the name of the cookie differ per start, so `ExpensesSuite` judges it over HTTP in both builds.
- The formats `regex`, `idn-email`, `idn-hostname`, `iri` and `iri-reference`: their checks rest on Java's engine of regular expressions and its tables of Unicode, so the Node.js build refuses to start a contract that names one (stibe's decision of 2026-12-24).
- A method that Node.js cannot parse, such as `FOO` or a lowercase `get`, which the JDK's server takes, and bytes beyond ASCII in a target, which it reads as Latin-1: the HTTP parser of Node.js refuses these with a bare 400.
- A request that Java's HTTP client cannot send, such as a path with `%2` or `%zz`.

## Who reads them

- Java: [`HttpCasesTest`](../../java/examples/src/test/java/cloud/debraighter/hexagon/examples/HttpCasesTest.java). With `-Dconformance.write=true` it writes the answers from the Java build, for a person to review before they are committed.
- Node.js: [`HttpCasesNodeTest`](../../java/examples/src/test/java/cloud/debraighter/hexagon/examples/HttpCasesNodeTest.java) starts the Node.js build through `NodeProcess` and compares its answers with the same files.
