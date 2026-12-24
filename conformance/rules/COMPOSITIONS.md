# Laws of compositions, stated before the run

This file is a pre-registration, as [LAWS.md](LAWS.md) is one for single rules. It states what both builds must keep when they link complete rules into a composition, how the cases are generated, what is measured, and when a run fails.
It is version 1, written before any build has run a case of `compositions.jsonl`. An independent review judges it blind before the freeze.
From the freeze of section 4 on, a change is an amendment at the end of this file, with its date and reason. A line above the amendments must then not be rewritten.

## 1. The question

Does the Node.js kernel link and run a composition exactly as the Java kernel does, for every composition that docs/rules.md admits and every composition it refuses?

An answer is what LAWS.md §1 defines: a value as canonical JSON text, or `invalid` with its stage. `compile` covers reading the rule document, reading the composition document and linking. `evaluate` covers reading the facts and running every rule.
"Java" means both Java paths: the interpreter `RuleComposition.run`, and the class that `CompositionSource` generates together with the rule classes it calls.

## 2. Hypotheses

- **H1.** On every case of `compositions.jsonl`, Node and both Java paths give the answer of the oracle.
- **H2.** The laws of section 3 hold in both builds on these cases.
- **H3.** Node gives Java's answer on each composition of the renewal example (`example/renewal/compositions.yaml`) for each of the 720 renewal facts of `cases.jsonl`, as Java writes them into `composition-renewal.jsonl`.

## 3. The laws

docs/rules.md, section "Compose complete rules", states compositions and decides every dispute. A composition document maps each name to `{root, inputs}`. `root` names a rule of the library, and `inputs` lists the facts that the caller gives.

| Law | Statement |
|---|---|
| K1 Substitution | A composition answers as each rule that the root reaches, run once in an order where each rule follows the rules it reads, on the facts and the results that it names. The root's result is the answer. |
| K2 Inlining | A rule `b` that reads the result of a rule `a` answers as one rule whose body is `b`'s body with `a`'s body written in place of `a`, when `a` has no guard and returns `number`, and `b` has no conditional. |
| K3 Sharing | A rule that two rules read answers as two copies of it under other names, each read once. |
| K4 Order | The order of the rules in their document, of the inputs of each rule, of the names under `inputs`, and of the compositions in their document changes no answer. |
| K5 Linking | A composition is `invalid` at `compile` when an input of a reachable rule is neither a listed fact nor a rule; a listed fact is also a rule; the rules form a cycle, also of one rule; a listed fact is read by no reachable rule; a fact is listed twice; the result that a rule reads is declared other than the rule's input, also `integer` against `number`; a rule that another reads declares no `returns`; two rules read one fact as two types; the root is no rule; a definition holds a member other than `root` and `inputs`, or lacks one; a name of a composition or a fact is no name; `inputs` is no list; the document holds no composition; or a composition is named twice. |
| K6 Facts | The caller gives exactly the listed facts, each of the type that the rules read it as. A missing fact, a fact more, a result of a rule given as a fact, and a fact of another type are `invalid` at `evaluate`. |
| K7 Eagerness | Every reachable rule runs. A rule that fails makes the composition `invalid` at `evaluate`, also where the root's own conditional would not read its result. Inside one rule a conditional stays lazy, as LAWS.md L5 states. |

A rule that fails is one whose guard is false, that divides by zero, or whose result breaks its declared `returns`, such as a fraction for `integer`.
The root may declare no `returns`; every other reachable rule must declare one.

## 4. The cases

`generator/compositions.py` writes `compositions.jsonl` beside this file, from `composition_graphs.py`, `composition_draws.py`, `composition_cases.py` and `composition_refusals.py`. It draws from the seed 20261225, uses the standard library of Python only and shares no code with either build.

Each line holds `id`, `law`, `label`, the rule document as `rules`, the composition document as `compositions`, the name `composition` of the one to run, the `facts` as a JSON object, and either `expected`, a value, or `invalid`, a stage.

- **The oracle.** The generator draws each rule as a tree of its own: sums of terms with integer coefficients, quotients, and a conditional `then if name > limit else otherwise`. It writes each tree as text with every part in parentheses, so precedence decides nothing. It computes each answer from the trees with `fractions.Fraction`: it runs the rules in their drawn order, checks each input and each declared `integer` for an integral value, checks each guard, and fails on a division by zero. It reads no text it wrote.
- **Facts** are integers from -6 to 6, so zeros, ties and signs come often. Types are `integer` and `number`, drawn per fact and per declared return.
- **K1.** 700 graphs of 1 to 7 rules over 1 to 4 facts. The last rule is the root and reads every rule that no other reads, so every rule is reachable; every fact is read. A rule draws 1 to 3 inputs from the facts and earlier rules, a guard in 15% of rules, and a quotient or a conditional in 45% of bodies. The root declares no `returns` in 30% of graphs.
- **K2.** 150 pairs: `b` over `a` and the facts as a composition, and the one rule with `a`'s body written in. The generator asserts that the oracle answers both alike.
- **K3.** 100 pairs: `a` read by `b1` and `b2`, which the root `d` reads, against two copies `a1` and `a2`. The generator asserts that both answer alike.
- **K4.** 100 pairs: a drawn graph, and the same graph with its rules, the inputs of each rule and the listed facts shuffled, and a second composition before it in the document. The moved line carries the answer of the drawn one.
- **K5.** 8 rounds of a chain `a`, `b`, `c` over two facts: the chain as a control, and each of the 17 refusals of K5 made by one change of it. 144 lines.
- **K6.** 10 rounds: the chain with its facts as a control, and 7 refusals: a fact missing, a fact more, a result given as a fact, a fact as a text, as a Boolean, as null, and `0.5` for an integer. 80 lines.
- **K7.** 50 pairs: a root `f1 if f0 > 0 else a` with `f0 > 0`, over a rule `a` that divides by `f0 - f0`, and the control where `a` divides by `f0`.
- **The file** holds 1,724 lines: 1,023 values, 565 invalid at `evaluate` and 136 invalid at `compile`. The generator refuses to write fewer per law than these counts.
- **The renewal file.** `composition-renewal.jsonl` holds, for each of the 720 renewal facts of `cases.jsonl` and each of the 8 compositions of the example, Java's answer, written by its interpreter before Node runs it. H3 compares Node with Java there, so Java is its oracle; the generated cases judge Java against the oracle of Python.

## 5. Measure and decision

- **Measure.** For each build and each Java path, the count of lines whose answer differs from the expected answer, by law and by stage.
- **Pass.** Zero differences in Node and in both Java paths on `compositions.jsonl`, and zero differences of Node on `composition-renewal.jsonl`.
- **Every line runs.** A difference does not stop the run; all differences are reported.
- **A Java difference** blocks the merge of Node's compositions. docs/rules.md decides whether Java or the oracle is wrong. Where it is silent, a person decides by an amendment that changes docs/rules.md, and the fault is fixed in Java or in the oracle in the same slice.
- **A Node difference** is a fault of Node and is fixed before its pull request merges.
- **No case is removed** to make a run pass. A case may only be corrected by an amendment that names it and the reason.

## 6. What this does not claim

- Each line compares the stage of a refusal, not its reason. A refusal of K5 that fails for another reason at `compile` still passes; the control of each round narrows this, but does not close it.
- The graphs use numbers only, and types written in the rule document. Records, lists, texts, enumerations and types from OpenAPI reach compositions only through the renewal file, whose answers Java writes.
- That each reachable rule runs exactly once is not observable in a value, since a rule has no effect. K3 judges that sharing changes no answer, not how often a rule runs.
- A composition that reads another composition is not part of the language and is not tested.
- The generated Java class of a composition is judged on the lines that compile. A refused composition never reaches the generator.

## Amendments
