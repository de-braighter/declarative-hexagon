# Cases of HTTP

Every build must answer the same requests to a woven resource with the same status, headers and body.

`cases.json` names each case, the weave file it starts, from the root of the repository, and the requests it sends in order. `javaCommit` names the commit of the Java build the answers were taken from.
`answers/<name>.json` holds, for each request, the status, the headers `Content-Type`, `Allow`, `X-Total-Count`, `Cache-Control` and `WWW-Authenticate`, and the body as its raw text.

## The form of a request

- `method`, `path`, and optionally `headers` and `body`, a text sent as it stands, so a case can send what is no JSON.
- `{n}` in a path stands for the id of the answer of the n-th request that answered 201, counted from 0. Ids are chosen by the server, so in a recorded body each id is written as `{n}` too.
- `"words": false` leaves out the words of a problem, `detail` and each `errors[].message`, and compares only the status, the property and the form. Two validators of JSON Schema word a mistake differently. Without it, every word must agree.
- Where two rows tie in the order of a list, their order depends on their ids, which differ per run; a case must then sort, page or limit so that no tie shows.

## What the cases hold

The fixture `fixtures/notes/` declares one resource with a text, an integer, a decimal, a boolean and a date, and every list parameter: `q`, `sort`, `limit`, `offset` and a filter per property.
The cases hold CRUD, read-only members, the order of members, mistakes of the schema, bodies that are no JSON object, numbers at Jackson's limit of 1000 digits and beyond a long, methods and `Allow`, paths with escapes, the decoding of a query as `java.net.URLDecoder` reads it, filters, search, sort and paging, the check of the origin, and texts with controls, emoji and lone surrogates.

## What the cases leave out

- Actions, states, rules and hooks: S3's later steps add them, judged by the suites of the shop and of the tasks.
- Parts under `at`, a store in SQL, messages and the sign-in.
- Formats of a string other than `date`: networknt asserts more of them than this fixture declares.
- A request that Java's HTTP client cannot send, such as a path with `%2` or `%zz`.

## Who reads them

- Java: [`HttpCasesTest`](../../java/examples/src/test/java/cloud/debraighter/hexagon/examples/HttpCasesTest.java). With `-Dconformance.write=true` it writes the answers from the Java build, for a person to review before they are committed.
- Node.js: [`HttpCasesNodeTest`](../../java/examples/src/test/java/cloud/debraighter/hexagon/examples/HttpCasesNodeTest.java) starts the Node.js build through `NodeProcess` and compares its answers with the same files.
