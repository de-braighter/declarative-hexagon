# Cases of the SQL store

Every build must keep the data of a woven application in PostgreSQL alike: the same tables and columns, the same record of them, and the same answers to a list.
A database that one build made must start the other build, and a build must refuse what the other refuses.

`cases.json` names each case, the weave file it starts, from the root of the repository, the statements of SQL that run before the start, and its steps in order. `javaCommit` names the commit of the Java build the answers were taken from.
`answers/<name>.json` holds the answer of the start first, then one answer for each step.
`addresses.json` holds what each build makes of the environment's `DATABASE_URL`, `DATABASE_USER` and `DATABASE_PASSWORD`, without a database: the kind of the database and, for PostgreSQL, the host, port, database, schema, sslmode and user that the driver connects with, or the words of the refusal. A case with `"signsIn": true` asks it for an application whose persons sign in at a provider, which must name where their data goes.

## The form of a case

- `setup` holds statements of SQL that run on the empty schema of the case before the application starts, such as a table that somebody else made. `{schema}` in a statement stands for the name of that schema.
- The start answers `{"started": true}`, with `said` holding the lines that the start said of the data, such as an entry that has run or a column that the contract gave up, or `refused` with the problems that the start names, in order of their text. `{schema}` in a problem stands for the name of the schema of the case.
- `request` holds `method`, `path` and optionally `body` and `headers`, as in the [cases of HTTP](../http/README.md). Its answer holds the status, the raw body, the header `X-Total-Count` of a list as `total`, and an `ETag` as `etag`.
- `{n}` in a path or a body stands for the id of the n-th item that a request created, counted from 0, and `{etag}` for the last ETag answered. In a recorded answer an id or a tag that the build chose for anything else is written as `{chosen}`.
- `tables` answers what the schema of the case holds: each column with its type and collation, each primary key, and the rows of the five record tables `__hexagon_columns`, `__hexagon_tables`, `__hexagon_migrations`, `__hexagon_words` and `__hexagon_shapes`. The table `__hexagon_numbers` keeps the last consecutive number of each row, and stands there even when no resource has one. `"tables": "b.c"` answers the same of the schema of the part `b.c`, `<schema>-b.c`.
- `restart` stops the application and starts it again on the same schema. A run with two builds starts the second build there.
- `endIdleConnections` ends every connection to the database that waits for its next statement, as a restart of the server or an administrator does.
- `"schemaInCapitals": true` names the schema of the case in capitals in the address, which PostgreSQL folds to the schema of the case.
- `"schemaQuoted": true` makes a schema of the name of the case's in capitals, and names it in quotes in the address, so PostgreSQL keeps the capitals.
- `"schemaMissing": true` names a schema in the address that is not there.
- `"start": "<weave file>"` stops the application and starts the version of that weave file on the same schema, as a later or an earlier release of the application. With `"beside": true` the running instance stays, and the new one starts beside it.
- `"sql": "<statement>"` runs a statement on the schema of the case between two steps, such as the removal of a record row.
- `"javaOnlyUntil": "<issue>"` marks a case that only the Java build runs until that issue is done; the Node.js run skips it and says why. No case carries it today.
- `"said"` in a step lists the lines that the application tells its operator at that start, beside its answer, such as a table whose data stays.
- Each case runs in a new schema of its own.

## What the cases hold

The catalog's tables and the record of them; each kind of value as its column keeps it, with a decimal of 20 digits; the order of a list, with empty values first upwards and last downwards and texts by their code; a search in any case and in Greek and Turkish letters; a page and its count; a filter of a number and a boolean; a whole number past the range of `bigint`; revisions and `If-Match` across a restart; a second start that finds its tables; a table that somebody else made; two resources that give one column two types; a name that PostgreSQL would cut off; a decimal of more digits than a request may hold, read back from its column; limit and offset at the range of a long; a schema named in capitals; a connection that the server ended between two requests; a migration that has run, met by a version without it; and the parts of an application, each in a schema of its own: with a part of a part, across a restart, with a part that cannot start, with two that cannot, without the schema of the address, with a name of a schema past 63 bytes, and after a schema named in capitals, with and without quotes; and the way back to an older version (#100): a visit that changes no table, the next start of the newer version that completes what the older one wrote, a version between the two that completes first, two visits in a row, a fill of a list whose lines the contract names by a reference, a second instance beside the first, a tag of an order across a visit, and each reason that closes the way back, also in one part of several; and the migrations of the tables (#107): new, kept, renamed, filled and dropped columns and tables, the words of a migrations file and its mistakes at every start, data that comes back, a rename of the ids, columns that go and come, and the limits that existing rows break, which are only said; and a start that does the actions that have become due; and the history of an item, which one build begins and the other goes on with, and which outlives the item; and the files of an item, whose contents stand in the table `__hexagon_files`, outlive a start, and go with their item and with a migration that drops their table.

The fixtures are `tagged`, a store that keeps revisions with a table and a column named in the weave file; `shared`, two resources in one table; `long`, a table whose name is longer than 63 signs; `parts`, notes of the application's own and the parts `a` and `b`, which has the part `c`; `parts-only`, an application whose only tables are those of its part; `history`, bills that are reminded by themselves and the history that tells of them; `files`, bills with photos, and in `gone` the later version without them; and `long-part`, a part whose name makes the name of its schema too long. `way-back/` holds versions of one application of patients and orders, which `way-back/make.py` writes: `v1` without migrations, and versions 2 and 3, each with the entries it names in its folder. `way-back-parts/` holds two versions of an application with two parts. `migrations/` holds the versions of the cases named "migrations: …", the application of requests and people of `MigrationTest`; `migrations/make.py` writes them and those cases.

## Answers that the cases settled

- A connection that the server ended while it waited is replaced before the next statement. The Java build answered the first request after it with 500, since its pool asks a connection only after half a second of rest. It now asks each connection before it hands it out, and so does the Node.js build, whose driver may hear of the end only after the next statement went out.
- A number of a column is read back with all its digits, also past the 1,000 digits that a request may hold.
- A migration that has run, met by a version whose file does not have it and that cannot read its words, stops the start in the words of Java's Visit, in both builds.
- The record keeps the words of each entry that has run, as Jackson writes what the entry says, and the shape inside each column of a list or an object, as the SHA-256 of its item schema with every reference followed. Both builds write and read them alike, so a database that one made starts the other.
- A part keeps its tables in the schema `<schema>-<part>`, beside the schema of the address, as Java's `Database.part` does; a part of a part is named `<schema>-b.c`. The schema is made when it is not there, and its name is taken exactly, in quotes. Every file is prepared before the first one keeps its tables, the application first and then its parts by their names, so a part with a problem leaves the tables of every other one unmade, and the problems of all parts come at once, each after `in part <name>: `.

## Who reads them

- Java: [`SqlCasesTest`](../../java/examples/src/test/java/cloud/debraighter/hexagon/examples/SqlCasesTest.java). With `-Dconformance.write=true` it writes the answers from the Java build, for a person to review before they are committed.
- Node.js: [`SqlCasesNodeTest`](../../java/examples/src/test/java/cloud/debraighter/hexagon/examples/SqlCasesNodeTest.java) runs each case three times: on Node.js alone, made by Java and started again by Node.js, and made by Node.js and started again by Java. Each must give the answers of the files.
- Both need a PostgreSQL in `POSTGRES_URL`, as the job `test` of CI has. Without it they are skipped.
- The address cases are read by [`DatabaseAddressCasesTest`](../../java/examples/src/test/java/cloud/debraighter/hexagon/examples/DatabaseAddressCasesTest.java) and by `node/sql/test/address-cases.test.ts`.

## Where the builds differ

These differences are platform limits, named here and in the member `node` of an address case:

- The Node.js build keeps the data in memory in its own store, not in H2. An address of a file of H2 is refused, since no driver of H2 runs in Node.js.
- The Node.js build reads only the settings `user`, `password`, `currentSchema`, `ssl`, `sslmode` and `ApplicationName` of an address, and refuses any other by its name, where Java hands it to its driver.
- An sslmode that pgjdbc does not know is refused by the Node.js build before the start, in its own words, and by Java at the first connection, in the words of its driver.
- `sslmode=prefer`, which pgjdbc takes when an address names none, asks the server for TLS in both builds, and reaches a server without TLS without it. The driver of Node.js cannot fall back by itself, so the first connection of a start tries, and every later one takes what it found. `sslmode=allow` connects without TLS in the Node.js build, where pgjdbc would try TLS after a refusal.
- A failure that PostgreSQL answers is written as pgjdbc writes it, with its severity, detail, hint, position and where. Any other failure, such as a host that does not answer, is written in the words of the driver of Node.js.
- The Java build sets the schema of a part on every connection it opens, and makes the schema again if somebody dropped it while the application runs. The Node.js build makes it once, at the start, and every connection names it.
- A row that breaks a keyword whose words the Node.js build has not copied from networknt, such as `not`, `oneOf` or `contains`, is said in the words of ajv. Whether a row or a fill breaks the schema is judged alike.
- A migrations file that YAML cannot read is refused in both builds, but in the words of each build's YAML reader.
- The record's `checked` is the SHA-256 of what Java's `Map.toString` and Jackson write of the columns and the schema. A text of the schema with a lone surrogate may be written differently; no case holds one.

## What the cases leave out

- The migrations of `MigrationTest` that need no database (`--check`), parts, a file of H2, and two starts at once: they stay tests of the Java build alone.
- Two instances at once, and a start while another start holds the lock. Both builds take the same advisory locks of PostgreSQL, but no case runs two at once.
- A part whose schema somebody else may not make. Both builds use a schema that is there, but no case runs as such a user.
