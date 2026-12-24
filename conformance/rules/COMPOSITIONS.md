# Laws of compositions, stated before the run

This file is a pre-registration, as [LAWS.md](LAWS.md) is one for single rules. It states what both builds must keep when they link complete rules into a composition, how the cases are generated, what is measured, and when a run fails.
Version 1 was written before any build had run a case of `compositions.jsonl`. An independent review judged it blind on 2026-12-24 ([review-compositions-1.md](review-compositions-1.md)). Version 2 took in its required changes. A second blind review judged it ([review-compositions-2.md](review-compositions-2.md)); this is version 3, which takes in that review's required changes and its re-check decides the freeze.
From the freeze of section 4 on, a change is an amendment at the end of this file, with its date and reason. A line above the amendments must then not be rewritten.

## 1. The question

Does the Node.js kernel link and run a composition exactly as the Java kernel does, for every composition that docs/rules.md admits and every composition it refuses?

An answer is what LAWS.md §1 defines: a value as canonical JSON text, or `invalid` with its stage. `compile` covers reading the rule document, reading the composition document and linking. `evaluate` covers reading the facts and running every rule.
"Java" means both Java paths: the interpreter `RuleComposition.run`, and the class that `CompositionSource` generates together with the rule classes it calls.

## 2. Hypotheses

- **H1.** On every case of `compositions.jsonl`, Node and both Java paths give the answer of the oracle.
- **H1b.** On every case of `composition-types.jsonl`, Node and the generated Java class give the answer that Java's interpreter wrote.
- **H2.** The laws of section 3 hold in both builds on these cases.
- **H3.** Node gives Java's answer on each composition of the renewal example (`example/renewal/compositions.yaml`) for each of the 720 renewal facts of `cases.jsonl`, as Java writes them into `composition-renewal.jsonl`.

## 3. The laws

docs/rules.md, section "Compose complete rules", states compositions and decides every dispute. A composition document maps each name to `{root, inputs}`. `root` names a rule of the library, and `inputs` lists the facts that the caller gives.

| Law | Statement |
|---|---|
| K1 Substitution | A composition answers as each rule that the root reaches, run once in an order where each rule follows the rules it reads, on the facts and the results that it names. The root's result is the answer. A rule of the library that the root does not reach neither runs nor links, so it refuses nothing but by the name of a listed fact (P2). |
| K2 Inlining | A rule `b` that reads the result of a rule `a` answers as one rule whose body is `b`'s body with `a`'s body written in place of `a`, when `a` has no guard and returns `number`, `b` has no conditional, and `b` reads each input of `a` with `a`'s type. |
| K3 Sharing | A rule that two rules read answers as two copies of it under other names, each read once. |
| K4 Order | The order of the rules in their document, of the inputs of each rule, of the names under `inputs`, and of the compositions in their document changes no answer. |
| K5 Linking | A composition document is `invalid` at `compile`, every composition in it, when one of its compositions does not link (P1). A composition does not link when an input of a reachable rule is neither a listed fact nor a rule; a listed fact shares its name with a rule of the library (P2); the rules form a cycle, also of one rule; a listed fact is read by no reachable rule; a fact is listed twice (P3); the type of a result that a rule reads differs from the type of the rule's input (P9); a rule that another reads declares no `returns`; two rules read one fact as two types (P4); the root is no rule; or two reachable rules have names that differ in case alone (P10). The document is refused when it is no mapping or holds no composition, when a definition is no mapping, holds a member other than `root` and `inputs` or lacks one, when `root` is no text, `inputs` no list or an entry of it no text (P5), when a name of a composition or a fact is no name (P6), when a composition is named twice, or when the document leaves the YAML subset of docs/rules.md (P7). |
| K6 Facts | The caller gives exactly the listed facts, each of the type that the rules read it as. A missing fact, a fact more, a result of a rule given as a fact, and a fact of another type are `invalid` at `evaluate` (P8). An integer may be written with a point, such as `3.0`, as LAWS.md L11 admits. |
| K7 Eagerness | Every reachable rule runs. A rule that fails makes the composition `invalid` at `evaluate`, also where the root's own conditional would not read its result, and where the root reads it as an input and never uses it. Inside one rule a conditional stays lazy, as LAWS.md L5 states. |

A rule that fails is one whose guard is false, that divides by zero, or whose result breaks its declared `returns`, such as a fraction for `integer`.
The root may declare no `returns`; every other reachable rule must declare one.

### 3.1 Choices of a person

docs/rules.md was silent, or left room, at the places P1 to P10. stibe decided them on 2026-12-24: P1 to P9 as Java does them, and P10 as proposed below. docs/rules.md now states each:

- **P1.** A composition that does not link refuses its whole document.
- **P2.** A listed fact must not share its name with any rule of the library. A fact is read before a rule of its name, so such a rule is never reached; the name alone refuses the composition.
- **P3.** A fact listed twice is refused.
- **P4.** Two rules that read one fact as two types are refused.
- **P5.** The strict form of a definition: exactly `root` and `inputs`, a list of texts, and one composition at least.
- **P6.** Names of compositions and facts follow the grammar of names, with keywords, functions, `acc` and `item` refused.
- **P7.** A composition document is read in the YAML subset of a rule document.
- **P8.** Every refusal of the facts comes at `evaluate`.
- **P9.** Two types are equal when Java's `Kernel.Type` holds them equal: a record's fields in any order; an enumeration's labels in their order; `minimum` and `maximum` as their text, so `0` and `0.0` differ; `required`, `nullable`, open records, `minLength` and `maxLength` count; an array of a schema with more than `type` and `items` is not streamable and so differs from a plain one. `composition-types.jsonl` holds each point.
- **P10.** Java's generated path cannot hold two rules whose names differ in case alone, since their classes clash, while its interpreter ran them. Every path now refuses two such rules that the root reaches, at `compile`, Java's interpreter too; a rule that the root does not reach is not judged. Facts and the names of compositions are not judged by case, since no class is generated for them.

## 4. The cases

`generator/compositions.py` writes `compositions.jsonl` beside this file, from `composition_graphs.py`, `composition_draws.py`, `composition_cases.py` and `composition_refusals.py`. It draws from the seed 20261225, uses the standard library of Python only and shares no code with either build. It refuses to write a file with fewer lines per law than below, or fewer than 140 lines of any answer.

Each line holds `id`, `law`, `label`, the rule document as `rules`, the composition document as `compositions`, the name `composition` of the one to run, the `facts` as a JSON object, and either `expected`, a value, or `invalid`, a stage.

- **The oracle.** The generator draws each rule as a tree of its own: sums of terms with integer coefficients, quotients, and a conditional `then if name > limit else otherwise`. It writes each tree as text. Coefficients, constants, the operands of a quotient and the branches of a conditional stand in parentheses; the terms of a sum stand bare, so a product binds tighter than a sum and a comparison tighter than the conditional, as LAWS.md 3.1 states. It computes each answer from the trees with `fractions.Fraction`: it finds the rules that the root reaches, runs them in their drawn order, checks each input and each declared `integer` for an integral value, checks each guard, and fails on a division by zero. It reads no text it wrote.
- **Facts** are integers from -6 to 6, so zeros, ties and signs come often. A fact of `number` is a quarter, such as `1.25`, in 30% of draws. Types are `integer` and `number`. A rule over a quotient or a `number` input declares `integer` in 15% of draws, so a broken `returns` stays one failure among others.
- **K1.** 700 graphs of 2 to 7 rules over 1 to 4 facts. The last rule is the root and reads every rule that no other reads, so every rule is reachable; every fact is read. A rule draws 1 to 3 inputs from the facts and earlier rules; the root, and at times another rule, adds what is still unread, so a rule reads up to 7. A guard stands in 15% of rules, and a quotient or a conditional in 45% of bodies. The root declares no `returns` in 30% of graphs.
- **K2.** 150 pairs: `b` over `a` and the facts as a composition, and the one rule with `a`'s body written in. Every type is `number`. The generator asserts that the oracle answers both alike.
- **K3.** 100 pairs: `a` read by `b1` and `b2`, which the root `d` reads, against two copies `a1` and `a2`. The two bodies differ in their coefficient of `a`, so `d` depends on `a`, and every pair gives a value. The generator asserts that both answer alike.
- **K4.** 100 groups of six lines. A drawn graph that gives a value, holds three rules or more, a rule of two inputs or more and two facts or more; then one line for each change: the rules in another order, the inputs of each rule in another order, the facts listed in another order, and another composition before it in the document; and one line that makes all four changes. Each moved line carries the answer of the drawn one.
- **K5.** 6 rounds. Three controls: the chain `a`, `b`, `c` over two facts, a root `k` that reads no fact, and a root `j` that reads one. Then the 31 refusals of K5, each made by one change of one control, so that each fails for its labelled reason alone; among them a tab between listed facts and a backslash before a slash in a comment for P7, compositions named `if`, `round` and `acc` for P6, and a composition that does not link before and after `c` for P1. Then 6 rounds of the chain beside rules the root does not reach, each rule in a line of its own and all of them in one more: one that would divide by zero, one without `returns`, one that reads an unlisted name, one that reads a listed fact as the other type, one that reads a rule without `returns`, and a rule `A` beside the reached `a`. Then 6 rounds of names that a JavaScript object holds: rules `valueOf` and `constructor`, facts `__proto__` and `toString`, and a composition `hasOwnProperty`, which give a value; a root `toString` that is no rule and an unused fact `hasOwnProperty`, refused at `compile`; and, under K6, facts of `__proto__` alone, refused at `evaluate`. Then 6 rounds of documents that the laws admit: `inputs` before `root`, facts listed by an alias, a composition named like a fact, and a composition named like a rule that is not its root. 288 lines.
- **K6.** 10 rounds: the chain with its facts as a control, two controls that write an integer as `3.0` and `-0.0`, and 7 refusals: a fact missing, a fact more, a result given as a fact, a fact as a text, as a Boolean, as null, and `0.5` for an integer. 100 lines, and the 6 lines of `__proto__` above.
- **K7.** 50 pairs: a root `f1 if f0 > 0 else a` with `f0 > 0`, over a rule `a` that fails by a division by zero, a false guard or a fraction for `integer`, in turn, and the control where `a` does not fail. In every second pair the root reads `a` as an input and never uses it. Then 50 lines of laziness: a conditional whose other branch divides by `f0 - f0`, in the root or in a dependency, with the test taking the safe branch in every second line and the other branch in the rest.
- **The file** holds 2,344 lines: 1,769 values, 377 invalid at `evaluate` and 198 invalid at `compile`. By law and answer: K1 484 values and 216 at `evaluate`; K2 290 and 10; K3 200 values; K4 600 values; K5 90 values and 198 at `compile`; K6 30 values and 76 at `evaluate`; K7 75 and 75.
- **The types file.** `generator/composition_types.py` writes the 20 questions of `composition-types.jsonl`, each a link of one type, with its schemas; `WriteCompositionAnswers` of Java's test sources writes the answers by the interpreter. The file covers P9: records with their fields in another order, a field of another type, another required set, an open record, a nullable field, a bound, the same bound written `0.0`, a bound left out or a maximum more, an integer of a schema against `integer`, an enumeration in its order, in another order, as its schema and as a text, a list of a schema with and without a description, and a text with a least length read as its schema and as a text. Python writes the questions and Java rewrites the file with its answers in its own spacing, so the freeze pins the file Java wrote, not a fresh run of Python.
- **The renewal file.** `composition-renewal.jsonl` holds 5,760 lines: for each of the 720 renewal facts of `cases.jsonl`, 240 of each library `renewal`, `renewal15` and `renewal20`, and each of the 8 compositions of the example, the interpreter's answer. Those facts hold no `signed`, `previousCapCents` or `manual`. For the n-th fact, counted from 0, `signed` is true unless n is a multiple of 3, `previousCapCents` is 10000, 9000, 8500 or 8000 by n modulo 4, and `manual` is true when n is a multiple of 5. Every line is a value, so H3 judges no refusal; the types file judges them.
- **The freeze** records the sha256 of the three data files and of each generator file, the Python version, and the commit of Java whose interpreter wrote the answers.

## 5. Measure and decision

- **Measure.** For each build and each Java path, the count of lines whose answer differs from the expected answer, by law and by stage, and the share of invalid answers per law.
- **What counts as invalid.** Only a refusal of the language is `invalid`: an `IllegalArgumentException` in Java, an `InvalidRule` in Node. An uncaught error, a stack overflow, and an answer that takes longer than 2 seconds, the bound of LAWS.md 3.3, are differences.
- **Pass.** Zero differences in Node and in both Java paths on `compositions.jsonl`, `composition-types.jsonl` and `composition-renewal.jsonl`.
- **Every line runs.** A difference does not stop the run; all differences are reported.
- **A Java difference** blocks the merge of Node's compositions. docs/rules.md decides whether Java or the oracle is wrong. Where it is silent, a person decides by an amendment that changes docs/rules.md, and the fault is fixed in Java or in the oracle in the same slice.
- **A Node difference** is a fault of Node and is fixed before its pull request merges.
- **No case is removed** to make a run pass. A case may only be corrected by an amendment that names it and the reason.

## 6. What this does not claim

- Each line compares the stage of a refusal, not its reason. Each refusal of K5 changes one control in one place, so it fails for its labelled reason alone, with these exceptions. A document of no compositions and a document that is a list hold no composition `c`, and a definition that is a text holds no `root`; no line can tell these apart from a missing composition or root. A fact name that is no name is not tested: no rule input can carry it, so it would also be read by no rule. Every fault of the facts answers `evaluate`, so the line of `__proto__` alone cannot tell a port that finds `toString` on an object's prototype from a correct one.
- The graphs use numbers only, and types written in the rule document. Records, lists, texts, enumerations and types from OpenAPI reach compositions through the types file and the renewal file, whose answers Java writes. Rules with `derive`, templates and folds reach them only through the renewal file.
- That each reachable rule runs exactly once is not observable in a value, since a rule has no effect. K3 judges that sharing changes no answer, not how often a rule runs.
- A composition that reads another composition is not part of the language and is not tested.
- docs/rules.md states no bound on the size of a composition. A chain of thousands of rules may overflow Java's linker or pass javac's limit for one method; no line tests it.
- A merge key `<<` and 51 aliases in a composition document are not tested; the subset of P7 holds them as for a rule document.
- The generated Java class of a composition is judged on the lines that compile. A refused composition never reaches the generator.

## Amendments

### Amendment 1: the freeze (2026-12-24)

- **Why.** Review 2 re-checked version 3 blind and its verdict is to freeze ([review-compositions-2.md](review-compositions-2.md)). No build has run a line of `compositions.jsonl`, `composition-types.jsonl` or `composition-renewal.jsonl` against Node or the generated Java class.
- **The choices.** stibe decided P1 to P10 on 2026-12-24 by a decision card: P1 to P9 as Java does them, and P10 refused at `compile` on every path. docs/rules.md states them.
- **The files.** Generated with Python 3.13.18 from the commit `dc6f968`. Java's interpreter, with the check of P10, wrote the answers of the types file and the renewal file from the same sources.
  - `compositions.jsonl` `541b83efa58a2d5829d762fca40d82fc9bc12f40be5ae8bf89d45a35c3b89bb7`: 2,344 lines, 1,769 values, 377 invalid at `evaluate`, 198 invalid at `compile`.
  - `composition-types.jsonl` `1425f23385e69d191e4a517f73933d8cd1b12844427b8d4dfa5aa9b9f44cf5f0`: 20 lines.
  - `composition-renewal.jsonl` `afad360948be7f02564c3ad6a48f79e21e72f34a04994df1133d79a2756857bb`: 5,760 lines.
- **The generator.**
  - `compositions.py` `ae48e29c05e7a1a99e0316abd344e9e493f18edbad858eaa7b3a9c6afeebc898`
  - `composition_graphs.py` `8e3fe6aa2dd2c7d5fdc15e1d3fb4ea0508b6b51b4d6e09c24f3bd49b749836df`
  - `composition_draws.py` `8bee8700562e1edf265c882daee54b9858ce3f5ae8088a0db82b8c59891c0283`
  - `composition_cases.py` `4705ca5f167fa45d9e20a7ef8f3bb299a2147d29bac27095d5ed3d9b95aed204`
  - `composition_refusals.py` `e52ac02839b293f63181a7eddf67e2468a554e0010eb635a39289dbbc707b34e`
  - `composition_types.py` `bd7ad831c2384955badfa6550ce611c7da8fc5034314051d706d0ebec48987d4`
  - `WriteCompositionAnswers.java` `7d643fd875987cddd2acf6f8f3615589aa6eeb55e4546f215a740cf53c956640`

### Amendment 2: the run (2026-12-24)

- **What ran.** Node's `compositions.test.ts` and Java's `CompositionCasesTest`, on the interpreter and on the classes that `CompositionSource` generates, read the three frozen files from the commit `b888f8e`.
- **Result.** Zero differences in Node and in both Java paths, on all 2,344 lines of `compositions.jsonl`, all 20 of `composition-types.jsonl` and all 5,760 of `composition-renewal.jsonl`. No line crashed and none took longer than 2 seconds. H1, H1b, H2 and H3 hold on these cases.
- **A check of the check.** With Node's check of P10 taken out, the six lines "two reached rules whose names differ in case alone" differ, and no other line does.
- **Findings.** None in this run. P10 was a difference between the two Java paths that review 1 found before the run; the interpreter now refuses such names too.

### Amendment 3: a bound found by the code review (2026-12-24)

- **Finding F1.** The code review of the pull request probed sizes that no line held. A chain of 1,300 to about 2,950 rules overflowed the stack of Java's linker while Node gave a value. At 3,000 rules Node overflowed too. A graph of 1,024 rules or more made javac refuse the generated class as "code too large", while the interpreter and Node answered. §6 named the risk only as "thousands of rules".
- **The bound.** One composition reaches at most 1,000 rules; a larger graph is `invalid` at `compile` in both builds. The linker counts the rules before it walks deeper, so a long chain is refused before its stack can overflow. Java's linker walks the inputs of a rule by a loop, not by `forEach` with a lambda, so that 1,000 levels hold in the test's thread too. docs/rules.md states the bound. This is a choice of the same kind as the three bounds that stibe chose for rules on 2026-12-24, and it is recorded here for that reason.
- **The cases.** `generator/composition_bounds.py` writes `composition-bounds.jsonl`: a chain of 1,000 rules, which gives 999; a chain of 1,001 and one of 3,000, both refused at `compile` without a crash; a tree of 511 rules, which gives 256; and a tree of 1,023, refused. Each answer is known by construction. Node and both Java paths give each answer.
- **The Java test.** The review found that a refusal of the generator alone was recorded as a refusal of compile on both Java paths, which could hide a difference between them. A refusal of the generator is now the answer of the generated path alone, so it differs from the interpreter.
- **Not changed.** A single rule with 2,500 inputs still makes javac refuse its class while the interpreter answers. That bound belongs to rules, not compositions, and predates this file; it is left for the step of versions.
