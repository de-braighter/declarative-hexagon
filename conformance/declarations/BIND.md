---
title: Binding rules in Node as Java does
status: run
date: 2026-12-24
---

# Binding rules in Node as Java does

This file records the check that Node's `compileRules` binds rules to a resource as Java's `Rules.bind` does.
It does not claim that Node runs a bound rule at a request: that belongs to slice S3.

## Question and hypothesis

- **Question.** Does Node answer every weave file that binds rules with the same model and the same problems as Java?
- **Hypothesis.** It does, on every case of `bind_cases.py`.
- **Measure.** The count of cases whose answer differs from Java's. The aim is 0.
- **Stop.** Any difference stops the merge; it becomes a finding, gets a fix and keeps its case.

## The oracle

Binding is a list of rejection rules, not an algebra, so no generated law and no oracle of its own judge it.
Java's build is the oracle: `DeclarationsCasesTest` with `-Dconformance.write=true` writes each answer, and a person reviews them.
This is my own decision, by the rule of 2026-12-14: a part with many rejection rules gets a spec oracle, and here Java's `Rules.bind` is the spec that `docs/rules.md` names.

## The cases

`bind_cases.py` writes 95 weave files under `fixtures/bind/` and their entries in `cases.json`. Each changes one thing of a binding that fits, so that it reaches one check of `Rules.bind`:

- hooks and points (7), the selection of a rule, a composition or a version, `allow` and the inputs (12);
- sources: proposed, stored and context, with their kinds, bounds and enumerations (22);
- JsonLogic sources (9), outputs (15), examples (20), versioned bindings with pins and an archive (9);
- weave files that cannot be read at all (3).

The base contract lies in `fixtures/bind/base/`; the versioned cases borrow `example/versioned-renewal/`.

## Limits

- The weave schema allows only scalars in `context`. A context fact of a record or null cannot reach a binding, so no case holds one.
- Core reads YAML numbers as doubles of JavaScript. A context fact `5.0` or a number of more than 17 digits may read otherwise than in Java's BigDecimal; no case holds one.
- Case 63 meant to set a rule's output by an action; Java refuses it first, since the action is not in the contract. The conflict itself is not reached.

## Record

- **The order was broken.** The answers of the first 95 cases were written by Java and Node ran on them before a blind review of the case list. This is recorded as it happened. Node passed every case: 135 of 135 with the 40 earlier cases. Cases that a review adds are frozen before Node runs on them.
- Hashes of the run: `bind_cases.py` 9f5d0fba…, `cases.json` 962a4db3….

## Amendments

### Amendment 1: the blind review and its cases (2026-12-24)

- **Why.** A blind review ([review-bind-1.md](review-bind-1.md)), which did not read Node, found 25 checks of `Rules.bind` that no case reached by the binding alone, 16 that need a fixture of their own, 4 behind the weave schema and 4 that no weave file reaches.
- **What changes.** `bind_more.py` adds 54 cases, b096 to b149; 21 of them read the new contract `fixtures/bind/extra/`, so `base/` and its answers stay unchanged.
  Three labels of the first list were wrong, as the review found, and now say what Java's answer tests: b025, b061, b083. Their weave files and answers did not change.
- **Not added.** An archive without pins and pins without rules are refused by the weave schema first, so `pins require a rule library` stays unreached. A resource without update, and a selector whose version differs in case alone, need a contract and pins of their own and stay open.
- **Freeze.** The answers were written by Java and reviewed before Node ran on them.
  sha256 of `bind_cases.py`, `bind_more.py` and `cases.json` together: 48a1052741d51b71…; of every `answers/bind-*.json` in order: 153eed96acc280b0…; of every file under `fixtures/bind/` in order: f03e0a420b301268….

### Amendment 2: the run on the frozen cases (2026-12-24)

- **Run.** Node ran on the 54 cases of Amendment 1 after their freeze. Two differed from Java; the stop rule held the merge until both were fixed.
- **G1.** Node's UTF-8 decoder dropped a leading byte order mark of a JsonLogic document, which Java refuses as `Invalid JsonLogic document: a byte order mark` (b146). The decoder now keeps it, and the reader refuses it by Java's message.
- **G2.** For data after the value of a JsonLogic document, Node answered `Unexpected data after JsonLogic document`; Java answers `Invalid JsonLogic document` (b148). Gson's strict reader refuses a second value by a syntax error, so Java's own check of data after the value never answers. Node now answers as Java does.
- **G3**, found while fixing G1. The reader of the rules file dropped a byte order mark in the same way. Java refuses such a file. Case b150 was added, answered by Java and frozen (answer sha256 123058ce…, weave file e8f98f3f…). Node failed it before the fix and passes it after.
- **Result.** Node passes 190 of 190 declarations cases, 150 of them of rule bindings, with no difference from Java.

### Amendment 3: the code review of the change (2026-12-24)

- **Why.** An independent review of the code found inputs where Node and Java would answer differently, which no case held.
- **Cases.** `review_cases` of `bind_more.py` adds b151 to b155, on the contract `fixtures/bind/review/`. Java answered them and they were frozen (answers sha256 e7b8a450…) before Node ran.
- **Run.** Before the fixes Node failed three of them; after them it passes 195 of 195 declarations cases, 155 of them of rule bindings.
- **G4.** Jackson's `asInt` wraps a number to 32 bits, parses a text and reads a Boolean as 1 or 0. Node cut a number to its integer part and read anything else as 0 (b151, b152). Node now reads them as Jackson does.
- **G5.** A binding named by an empty text counted as the binding of create where no hook of create exists (b154). Node now looks for it only when that hook exists.
- **G6, in Java.** `Map.copyOf` kept the outputs of a binding in an order that changes with each start of the JVM, so the first problem of two could differ from run to run. Java now keeps the file order, as Node does (b155).
- **Limits, not fixed here.** Core reads a weave file into plain objects of JavaScript, which put names that look like integers first and lose the name `__proto__`. Java keeps the file order, so its first problem may be another one. Core also reads numbers as doubles: `readOnly: 1.0` counts as true in Node but not in Java's BigDecimal, and a bound such as `1e400` reads as Infinity. These belong to core's reader of slice S1, and stay open there.

### Amendment 4: the limits of core's reader closed (2026-12-24)

- The two limits of Amendment 3 are closed in slice S1 by the 32 cases of `fixtures/reader/`, which `reader_cases.py` lists. Core keeps the order of the file and a name `__proto__` (int-keys, proto-store, store-proto-order). It knows a decimal as Java does, in a bound and an example value too (readonly-decimal, enum-decimal, enum-compare, bounded-precise, check-precise).
- Java answered the first ten cases before Node ran on them. Node failed four of the first nine before the first fix. A review of that fix then ran both builds on 22 fixtures of its own and found nine more differences. Those fixtures joined the cases, answered by Java; Node passes all 32 after the second fix.
- A context fact keeps how the file writes it: `24.0` is a number to a JsonLogic input, as in Java, and `24.000000000000000001` is no whole number (context-precise, which Node failed before the fix).

### Amendment 5: lists in rules and rules before an action (2026-12-24)

- **Why.** Java's `Rules.bind` changed: a rule may read a list, and it may stand before an action. `fit_cases.py` and `action_cases.py` write 73 cases for both, and nine answers of the earlier cases changed with the messages of Java: b005, b025, b032, b034, b097, b108, b116, b130 and b135.
  b116 was accepted before. Nothing fills its read-only source, so the start refuses it now; `action-filled-before` holds the source that is accepted.
- **Order.** The first 60 answers were written by Java and reviewed before Node ran on them. A review of the code, by a reader who had not written it, then found the points below. Their cases were written with the fixes.
- **G7, in both.** An action writes its input into the item as it came, but only the property was judged. A rule could meet a text longer than it takes, or a null behind two references (action-filled-longer, action-filled-null).
  Only an action that can come before the rule counts (action-filled-later, action-filled-again).
- **G8, in both.** A state that a client may write is reached without the action that fills a property (action-filled-writable). It counts only where the contract has an update (action-filled-first-state).
- **G9, in both.** A length that is no whole number, or is beyond 32 bits, counted as a limit, although it limits no request (fit-length-text, fit-length-fraction, b151). One written as `80.0` is whole and does limit it (fit-length-decimal). The answer of b151 changed for this reason.
- **G10, in Java.** The order of the required fields of a rule changed with each start of the JVM, so the first problem of two did too (fit-none-required).
- **G11, in Node.** A bound beyond 2^53 was read as a double (fit-long, fit-long-wider).
- **The refusal** of a binding is part of the recorded model now, so a build that loses it fails.
- **Limit.** A bound of more than 1000 digits stops the start of the Node build with a message of its own, where Java compares it.
