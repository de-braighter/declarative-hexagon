# Shared cases of the stores of chunks

These cases judge the two stores that a run of the chunk worker needs: the versioned source, which offers the items of the revision that a run opened at, page by page, and the checkpoints of a run.
Java's `VersionedChunkSource` and `SqlChunkCheckpoint` answer them on H2 and on PostgreSQL, the Node.js build's `versionedChunkSourceOf` and `chunkCheckpointsOf` of `node/sql` on PostgreSQL.

- `cases.py` writes `cases.json`: the steps of the Java test of the stores, their edges, and 120 cases of random steps from a fixed seed.
- `ChunkStoreCasesTest` writes `answers.json` from H2 with `-Dconformance.write=true`, and checks H2 and, where `POSTGRES_URL` names one, PostgreSQL against it.
- `node/sql/test/chunk-store-cases.test.ts` checks the Node.js build against it, where `POSTGRES_URL` names a PostgreSQL.

## The form of a case

Each case runs in a database of its own. A step is one of these:

- `put` an item with `id` and `price`, the item itself being the two; `remove` the item of an `id`; `collect` the versions that no run still needs, answered by their count.
- `open` a `run`, answered by its first token. Each open uses a new instance of the source, as a process that starts again does.
- `request` a page of a `run` with a `token` and a `limit`, answered by the delivery's token, its items as their exact text, and the next token; `finish` or `cancel` the run.
- `checkpoint` the states of a `run` that started at `token`; `load` them; `commit` an `expected` state and the `next` one, answered by whether it took them.

A token is named `first`, `last` (of the last delivery) or `next` (that delivery's successor), or by its text. An answer writes each token as `{token1}`, `{token2}` and so on, in the order it first appears, since the source makes them at random. A refusal is answered as `{"refused": <message>}` in Java's words.

## Settled answers

- Both stores refuse a text that holds a NUL or a lone surrogate, as an id, a run, a token, a checkpoint or a result, with "malformed text": PostgreSQL holds no NUL, and pgjdbc writes a lone surrogate as `?` where the driver of Node.js writes U+FFFD, so the two would store different texts.
- Both refuse a price with more than 1,000 digits before or after its point with "invalid price", as many as a rule computes with; Node.js refuses a text that Java's `BigDecimal` would not read the same way, such as `NaN` or ` 4 `.
- A step that the form of a case does not allow, such as a limit of 1.5 or a revision past 2^53 - 1, which JavaScript's JSON would round, is answered "malformed case" by both runners.
