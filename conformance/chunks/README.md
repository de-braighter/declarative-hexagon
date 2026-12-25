# Shared cases of the chunk worker

These cases show that the chunk worker of both builds reads a source page by page, folds each page with a compiled rule, keeps a checkpoint after each step and ends with the same result.
Java's [`ChunkWorker`](../../java/core/src/main/java/cloud/debraighter/hexagon/batch/ChunkWorker.java) is the oracle; [`node/chunks`](../../node/chunks/) is the Node.js build.

## What a case holds

`cases.json` holds the cases; `cases.py` writes it. It holds 31 cases by hand and 200 generated ones of the seed `20261225`.
A case names:

- `rule`, a rule of [`example/chunks/rules.yaml`](../../example/chunks/rules.yaml), and `context`, the values the rule reads beside the page;
- `limit`, the most items of one request, and `start`, a stored state to start from, when the case does not start from nothing;
- `deliveries`, the page the source answers for each token: its items and the next token, or `null` on the last page;
- `steps`, what the worker does in turn. A step is one step of the worker, or the whole run with `run: true`. It may also script a fault:
  - `request: "fails"`: the request throws;
  - `progress: <state>`: another worker stored this state before the first request of the step;
  - `deliver`: the source answers this delivery instead of the scripted one;
  - `commit: "lost"`: the commit is stored, but its answer is lost;
  - `finish: "fails"`: the finish of the source throws;
  - `later: <state>`: another worker stores this state right after the second load of the step, so a worker that loads a third time sees it.

Both harnesses refuse a case that breaks this form, such as a revision that is not a whole number or a missing member, as a fault of the case. It never becomes an answer.
A revision counts as far as Java's `long`; the Node.js build holds it as a bigint.

A state holds its revision, phase, token, checkpoint and result; the checkpoint and the result are the rule's exact encoding, as Base64.
A number in a page keeps all its digits, so `cases.json` writes it unquoted as it stands.

## The answers

`answers.json` holds, for each case, the answer to the start of the worker and, for each step, the state or result it answered or the problem it refused with, the state stored after it, and the calls the source received.
Java writes it: `mvn -pl spring-examples -am test -Dtest=ChunkCasesTest -Dconformance.write=true` in `java/`. Without the property, the test compares.
`node --test chunks/test/chunk-cases.test.ts` in `node/` compares the Node.js build with it.

## What the cases do not claim

The checkpoint store and the versioned source of SQL are not judged here; they come with a later step of the slice.
