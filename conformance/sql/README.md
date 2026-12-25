# Cases of the SQL store

Every build must keep the data of a woven application in PostgreSQL alike: the same tables and columns, the same record of them, and the same answers to a list.
A database that one build made must start the other build, and a build must refuse what the other refuses.

`cases.json` names each case, the weave file it starts, from the root of the repository, the statements of SQL that run before the start, and its steps in order. `javaCommit` names the commit of the Java build the answers were taken from.
`answers/<name>.json` holds the answer of the start first, then one answer for each step.
`addresses.json` holds what each build makes of the environment's `DATABASE_URL`, `DATABASE_USER` and `DATABASE_PASSWORD`, without a database: the kind of the database and, for PostgreSQL, the host, port, database, schema, sslmode and user that the driver connects with, or the words of the refusal.

## The form of a case

- `setup` holds statements of SQL that run on the empty schema of the case before the application starts, such as a table that somebody else made.
- The start answers `{"started": true}`, or `refused` with the problems that the start names, in order of their text.
- `request` holds `method`, `path` and optionally `body` and `headers`, as in the [cases of HTTP](../http/README.md). Its answer holds the status, the raw body, the header `X-Total-Count` of a list as `total`, and an `ETag` as `etag`.
- `{n}` in a path or a body stands for the id of the n-th item that a request created, counted from 0, and `{etag}` for the last ETag answered. In a recorded answer an id or a tag that the build chose for anything else is written as `{chosen}`.
- `tables` answers what the schema of the case holds: each column with its type and collation, each primary key, and the rows of the three record tables `__hexagon_columns`, `__hexagon_tables` and `__hexagon_migrations`.
- `restart` stops the application and starts it again on the same schema. A run with two builds starts the second build there.
- `endIdleConnections` ends every connection to the database that waits for its next statement, as a restart of the server or an administrator does.
- `"schemaInCapitals": true` names the schema of the case in capitals in the address, which PostgreSQL folds to the schema of the case.
- Each case runs in a new schema of its own.

## What the cases hold

The catalog's tables and the record of them; each kind of value as its column keeps it, with a decimal of 20 digits; the order of a list, with empty values first upwards and last downwards and texts by their code; a search in any case and in Greek and Turkish letters; a page and its count; a filter of a number and a boolean; a whole number past the range of `bigint`; revisions and `If-Match` across a restart; a second start that finds its tables; a table that somebody else made; two resources that give one column two types; a name that PostgreSQL would cut off; a decimal of more digits than a request may hold, read back from its column; limit and offset at the range of a long; a schema named in capitals; a connection that the server ended between two requests; and a migration that has run, met by a version without it.

The fixtures are `tagged`, a store that keeps revisions with a table and a column named in the weave file; `shared`, two resources in one table; and `long`, a table whose name is longer than 63 signs.

## Answers that the cases settled

- A connection that the server ended while it waited is replaced before the next statement. The Java build answered the first request after it with 500, since its pool asks a connection only after half a second of rest. It now asks each connection before it hands it out, and so does the Node.js build, whose driver may hear of the end only after the next statement went out.
- A number of a column is read back with all its digits, also past the 1,000 digits that a request may hold.
- A migration that has run, met by a version whose file does not have it, stops the start in the words of Java's Change, in both builds.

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
- The record's `checked` is the SHA-256 of what Java's `Map.toString` and Jackson write of the columns and the schema. A text of the schema with a lone surrogate may be written differently; no case holds one.

## What the cases leave out

- A change of the tables: a new or removed column, a migration and a rename. The Java build changes the tables; the Node.js build refuses such a start with the words "the Node.js build cannot change tables yet. Start the Java build on this database once". It comes with step 2 of #107, after #100.
- The parts of an application, each in a schema of its own. The Node.js build refuses parts at the start today.
- Two instances at once, and a start while another start holds the lock. Both builds take the same advisory locks of PostgreSQL, but no case runs two at once.
