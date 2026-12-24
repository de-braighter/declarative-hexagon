# Review 2 of the laws of compositions and their generator, blind

A second independent reviewer judged COMPOSITIONS.md version 2 and its generator on 2026-12-24. The reviewer is a model session that had written neither, nor review 1.
It judged them against docs/rules.md, section "Compose complete rules", LAWS.md and [review-compositions-1.md](review-compositions-1.md). It read Java's `RuleComposition`, `Kernel`, `RuleYaml`, `RuleTypes`, `RuleCompiler`, `ExpressionParser`, `CompositionSource`, `RuleSource` and `WriteCompositionAnswers` to name where a law takes Java's behaviour.
It ran no build on `compositions.jsonl`, `composition-types.jsonl` or any line of them, read no code of Node, and edited no file but this one.
During the review the person decided P1 to P10, and the generator gained the refusal of P10 and a rule `A` in the library lines. This review judges the files as they stood after that change.

## Verdict

**Change and re-review.** The oracle is right on all 2,248 lines, the counts of section 4 are true, and the file is deterministic.
Nine of the ten findings of review 1 are resolved. M1 is resolved for all but two lines: one refusal still fails for a second reason, and two need a note in section 6.
P2 is not stated precisely enough to tell its line apart from another. Some refusals of K5 have no line, one question of the types file has no control, and no case file holds a name that a JavaScript object already has.
Each fix is small. A re-review of the changed lines alone is enough.

## What was checked

- **Determinism.** A fresh run of `generator/compositions.py` with Python 3.13.18 rewrote the file byte for byte, with `PYTHONHASHSEED` 0 and 7, with `python3 -O`, and with Python 3.12. sha256 `839820f016ba6e0bc277be9d2fc9d99cd48407ba2d25101da43df15216762a94`.
- **Counts.** 2,248 lines: 1,727 values, 371 invalid at `evaluate`, 150 invalid at `compile`. By law and answer: K1 484 and 216, K2 290 and 10, K3 200, K4 600, K5 48 and 150, K6 30 and 70, K7 75 and 75. They match section 4 as it now stands.
- **Recomputation.** The reviewer wrote its own checker, outside the repository, which imports nothing from the generator and shares no code with review 1's checker.
  It composes each YAML document to nodes with scalars kept as text, parses every expression by precedence climbing, links as Java's `Linker` does (a listed name is read as a fact), reads facts as JSON with `Decimal`, and runs the rules in post-order with `Fraction`.
  All 2,248 answers agree: every value and every stage. Every K2, K3 and K4 group gives one answer.
- **Reasons.** For each line of K5, K6 and K7 the checker lists every reason of refusal that holds, reading the documents leniently. Every refusal holds its labelled reason, and every control, library line and admitted document holds none. The exceptions are M1 and M2.
- **K4.** All 100 groups give a value, hold three rules or more, two facts or more and a rule of two inputs or more. In every group the rules move, every rule of two inputs or more moves its inputs, the facts move, and `first` stands before `c`.
- **K7.** The 50 eager pairs hold each of the three failures, division, guard and fraction, both with the root reading `a` in its conditional and with the root listing `a` and never using it. Every control gives a value. The 50 lines of laziness hold the division in the root and in a dependency, each with the safe and the other branch taken.
- **Facts.** 744 facts of `number` are JSON decimals, 161 K1 lines hold a quarter that is not integral, and every decimal of the file is a quarter, so `Fraction(float)` is exact. K6 writes `3.0` and `-0.0` for an integer, as JSON text.
- **The renewal file.** It is unchanged since review 1 (sha256 `afad3609…57bb`). It holds 5,760 values, 1,920 per library. Each line's `signed`, `previousCapCents` and `manual` follow section 4 for the n-th of the 720 renewal facts, and every other fact equals `cases.jsonl`.
- **The types file.** A fresh run of `composition_types.py` writes the same 19 questions as the file holds, once Java's answers are removed. Each question was judged against `RuleTypes` and `ExpressionParser`: a field that is not required or is nullable compiles in `a.x + a.y`, and `minimum: 0.0` is a valid bound. Those questions therefore fail only at the link.

### Review 1, finding by finding

| # | State | Note |
|---|---|---|
| M1 | Resolved but for M1 and M2 below | The six lines of review 1 now fail for their labelled reason alone. Of the new refusals, the raw tab fails twice. The list document and the definition that is a text cannot be separated. |
| M2 | Resolved | Section 5 counts an uncaught error, a stack overflow and a time-out of 2 seconds as a difference. |
| M3 | Resolved | Six library lines hold unreached rules that would fail, lack `returns`, read an unlisted name, read a fact as the other type, read a rule without `returns`, and differ in case from `a`. See M3 below for P2. |
| M4 | Resolved | P1 is stated and "a second composition that does not link" tests it. |
| M5 | Resolved | 50 lines of laziness. |
| M6 | Resolved but for M5 below | 19 questions answered by Java's interpreter. |
| M7 | Resolved | P1 to P10 listed, decided and written into docs/rules.md. |
| M8 | Resolved | See K4 above. |
| M9 | Resolved in section 4 | The docstring of `text_of` is still false (S1). |
| M10 | Resolved | Freeze bullet and the derivation of the three facts. |

## Required changes (must)

| # | Finding | Where | Example | Fix |
|---|---|---|---|---|
| M1 | "A raw tab in the document" is not YAML at all. The tab stands in the indentation of `root`, where YAML 1.1 and 1.2 both refuse it. A port without the check of the subset still answers `compile`. Since it is the only line of P7, P7 is untested. | `composition_refusals.py`, `raw_tab` | `'c:\n\troot: c\n  inputs: [f0, f1]\n'`. PyYAML refuses it at line 2, column 1. | Put the tab where YAML admits it, such as `inputs: [f0,\tf1]` or in a comment `root: c # a\tnote`. Add one more line of the subset, such as `\/` in a quoted scalar or a flow sequence over two lines, each with the valid document as its control. |
| M2 | Section 6 names one refusal that no line can separate: the document of no compositions. Two new refusals are of the same kind. A list document holds no composition `c`, and a definition that is a text holds no `root`. A port that lacks either check still refuses for the missing composition or the missing root. | COMPOSITIONS §6; `list_document`, `definition_text` | `- c` and `c: c`. | Name both in section 6 beside the empty document, and say that they test only that the stage is `compile`. |
| M3 | P2 is not stated precisely, and its new line adds nothing to "a fact named as a rule". Whether a rule is reached depends on P2 itself, since a fact may shadow it. If a listed fact is read first, rule `a` of "a fact named as a rule" is unreached too, as `k` is. If a rule is read first, both lines are refused anyway as a fact read by no rule. No line can tell "any rule" from "a reached rule". The two lines differ only in their control. K1 also says an unreached rule "refuses nothing", which P2 contradicts. | COMPOSITIONS §3.1 P2, K1; docs/rules.md, the bullet on listed facts; `fact_named_unreached_rule` | `k1…` "a fact named as a rule that the root does not reach": the root reads `k` and lists it as a fact. | State what the person decided in a form that a test can judge: "a listed fact must not share its name with any rule of the library, so no name is read as a fact in place of a rule". Relabel the line "…that the control does not reach". In K1 write "refuses nothing but the name of a listed fact (P2)". |
| M4 | K5 states refusals that no line tests. A definition that lacks `root` has none. A port that takes the composition's name as its root then links `c` and gives a value. P6 refuses keywords, functions, `acc` and `item` as names of compositions, but only `1c` is tested, so a port that checks the pattern alone passes. | COMPOSITIONS §3 K5, §3.1 P5 and P6; `composition_refusals.py`, `REFUSALS` | No line holds `c:\n  inputs: [f0, f1]\n`, nor a composition named `if`, `round` or `acc`. | Add "a composition without root", `c:\n  inputs: [f0, f1]\n`, with the chain as control. Add a valid `c` beside a composition named `if`, one named `round` and one named `acc`, each refused at `compile`, as `bad_name` does for `1c`. |
| M5 | Question `t018`, "a text with a least length read as a text", has no control. No question reads `Name` as `Name`, so a refusal of rule `a` itself would pass as the labelled one. P9 and docs/rules.md also do not name `minLength` and `maxLength`, though `t018` judges `minLength`. | `composition_types.py`, `CASES`; COMPOSITIONS §3.1 P9; docs/rules.md, the bullet on types | `t018` is the only question of a text schema. | Add "a text with a least length read as the same", `scalar_rules(ref("Name"), ref("Name"), "\"'ab'\"")`, and have Java answer it. Name the lengths in P9 and in docs/rules.md, or say that they count as the bounds do. |
| M6 | A Node port would likely get one kind of name wrong, and no case file tests it. `constructor`, `toString`, `hasOwnProperty`, `valueOf` and `__proto__` are valid names by the grammar and in Java. A port that keeps rules, facts or compositions in plain objects finds them on the prototype. It would then take `toString` for a rule, refuse a fact `constructor` as named like a rule, or lose a fact `__proto__`. No line of any `.jsonl` of `conformance/rules/` holds these names. | COMPOSITIONS §4 K5 and K6 | A root `toString` with no such rule must be refused. In Java it is, by `unknown rule`. | Add lines with a rule, a fact and a composition named `constructor` and `__proto__`, which give values. Add a root `toString` with no such rule, and a fact `hasOwnProperty` that no rule reads, both refused at `compile`. Add facts `{"__proto__": 1, …}` that miss a listed fact, refused at `evaluate`. |

## Changes that should be made (should)

- **S1. A false docstring.** `text_of` in `composition_graphs.py` still says "every part in parentheses, so precedence never decides it". Section 4 now says what is true; the docstring must too, as docs/coding-rules.md requires of a comment.
- **S2. Asserts that `-O` skips.** The equality checks of K2 and K3 in `composition_cases.py` are still `assert`. Section 4 says the generator asserts them. Use `require` of `compositions.py`.
- **S3. What the generator refuses.** Section 4 says it refuses a file "with fewer lines per law or per answer than below". The code checks the least per law and at least 140 per kind of answer, not the counts below. Say so, or check the counts by law and answer.
- **S4. One library line, six faults.** Each library line holds all six unreached rules, so a fault does not name its rule. Write each rule as a line of its own beside the line of all six, as K4 now does. The rule `A` is the control of P10 and deserves its own line most.
- **S5. Types of a fact.** P4 compares the types of one fact by the same equality as P9, but every line compares `integer` with `number`. Add questions where two rules read one fact as `Pair` and `Swapped`, which links, and as `Pair` and `OnlyX`, which does not.
- **S6. Lenient readers of lists.** "A root that is a list" and "an input that is a list" find a port that turns `[c]` into `c`. They miss a port that drops an entry that is no text, which then fails for a missing fact. Add `inputs: [f0, f1, [f2]]` with the chain.
- **S7. Facts that a reader of doubles loses.** The oracle reads facts by `Fraction(float)`, which is exact for quarters alone; read them as `Decimal`, so that a later change cannot break it unseen. A port may bind the facts of a composition by a path of its own. Add an integer fact of 9007199254740993 and a fact `1E+1` for an integer, which L11 admits.
- **S8. The order of writing the types file.** `composition_types.py` writes questions without answers, and Java rewrites the file in its own spacing. A fresh Python run therefore never matches the frozen bytes. The freeze should say the order and that the questions are compared, not the bytes.
- **S9. P10 at its edge.** Say that facts and names of compositions are not judged by case, since no class is generated for them. Say that Java's interpreter must gain the check, since `RuleComposition` does not refuse such names today, and that the generated path must refuse them at `compile`, not when it writes sources.
- **S10. One bad composition before.** P1 is tested only with the bad `d` after `c`. Add a line with `d` before `c`, so a port that stops reading once it has linked `c` is found.
- **S11. Wording of K5.** "Then 6 libraries that hold the chain beside rules …: one that would divide by zero, …" reads as five kinds of library. Write "6 libraries, each holding the chain beside six rules that the root does not reach: …".

## What was found sound

- The oracle: reachability, the drawn order, each input and `returns: integer` checked, guards, exact division, and quarter facts as JSON decimals. An independent parser of the printed texts gives every answer.
- The refusals of review 1's M1 now fail for their labelled reason alone, and so do the new ones but those of M1 and M2: reach by a fact, inputs as a mapping, root and input as lists, the second composition that does not link, and the names that differ in case alone.
- The controls `3.0` and `-0.0` give values, and every library line and every admitted document gives the value of the chain: `inputs` before `root`, an alias, a composition named like a fact, and a composition `b` whose root is `c`.
- K7: all three failures, read and unread, beside their controls, and laziness in the root and in a dependency.
- The types file: 18 of 19 questions differ from a control in one place, and each fails, if at all, at the link alone. `t008` changes the bound and the form of `integer` together; `t010` and `t011` show the form to be equal, so the question still holds.
- P1, P3, P4, P5, P7, P8 and P10 are stated precisely. P6 and P9 are too, but for the parts that M4 and M5 name.

## What this review does not claim

It does not claim that the laws are complete, nor that either build is right. It judged no line against a build.
The reviewer's checker lies outside the repository and is not part of the freeze.
It read Java's source only to judge whether a line fails for its labelled reason and to name the choices of P1 to P10. It did not judge whether Java implements docs/rules.md.

## Re-check of version 3

The reviewer re-checked version 3 of COMPOSITIONS.md, its generator and `composition-types.jsonl` at commit `33081ac`, still blind. It ran no build on any line, read no code of Node, and judged only the findings above and the lines that came with them.

### What was checked

- **Determinism.** A fresh run of `generator/compositions.py` with Python 3.13.18 rewrote the file byte for byte, with `PYTHONHASHSEED` 0 and 9 and with `python3 -O`. sha256 `541b83efa58a2d5829d762fca40d82fc9bc12f40be5ae8bf89d45a35c3b89bb7`.
- **Counts.** 2,344 lines: 1,769 values, 377 invalid at `evaluate`, 198 invalid at `compile`. K5 holds 288 lines: 90 values and 198 at `compile`. K6 holds 106 lines: 30 values and 76 at `evaluate`. The other laws are unchanged. All match section 4.
- **Recomputation.** The reviewer's checker gives the answer of every one of the 2,344 lines.
- **Reasons.** Every new refusal holds its labelled reason and no other. Every new control, library line and line of names gives a value. The exception is the raw tab, below.
- **The types file.** 20 questions. The new `t018` reads `Name` as `Name` and gives `ab`, so `t019`, `Name` read as `string`, now differs from a valid control in one place.

### The findings

| # | State | Note |
|---|---|---|
| M1 | Resolved | The tab now stands between the entries of a flow list. A reader of YAML 1.2 admits it, so a Node port without the subset check gives a value. A reader of YAML 1.1 refuses it, as PyYAML does; Java's check of the subset refuses it first. That divergence is what the subset exists for. The backslash before a slash stands in a comment, which every reader admits. docs/rules.md refuses it "anywhere in the document", so it fails for that reason alone. |
| M2 | Resolved in substance | Section 6 names the list document and the definition that is a text. Its wording is wrong in two places (M7). |
| M3 | Resolved | P2 and docs/rules.md now say that a listed fact must not share its name with any rule, and that a fact is read first. K1 names P2. The line is relabelled "…that the control does not reach". |
| M4 | Resolved | "A composition without root" fails only for its missing root. A port that takes the composition's name as its root links `c` and gives a value. The compositions `if`, `round` and `acc` stand beside a valid `c`, and each fails only by its name. |
| M5 | Resolved | `t018` is the control. P9 and docs/rules.md name `minLength` and `maxLength`. |
| M6 | Resolved | Rules `valueOf` and `constructor`, facts `__proto__` and `toString`, and a composition `hasOwnProperty` give a value. The root `toString` fails only as no rule, and the fact `hasOwnProperty` only as unused. The K6 line with `__proto__` alone fails only for the missing `toString`. A port that finds `toString` on the prototype fails there too, at the same stage, so this line finds less than the other three (S12). |
| S1 | Resolved | The docstring of `text_of` is true. |
| S2 | Resolved | K2 and K3 check by `require`; the file is the same under `-O`. |
| S3 | Resolved | Section 4 says what the generator refuses. |
| S4 | Resolved | One line per unreached rule, and one with all of them. `z5` now reads `z6`, which has no `returns` and stands only in its own line and in the line of all. |
| S7 | Partly | The oracle reads each fact from its decimal text. No line holds an integer beyond 2^53 or `1E+1`; that part was not taken. |
| S9 | Resolved | P10 says that Java's interpreter refuses too, and that facts and compositions are not judged by case. |
| S10 | Resolved | "A first composition that does not link" stands before `c`. |
| S11 | Resolved | Section 4 says that each round of the library holds every unreached rule. |

### Required change (must)

| # | Finding | Where | Fix |
|---|---|---|---|
| M7 | The first bullet of section 6 is wrong in two places, and it cannot be corrected after the freeze. It says "with two exceptions" and then names four cases: the empty document, the list document, the definition that is a text, and the fact name that is no name. It also says that a definition that is a text lacks the composition `c`. It does not: `c: c` holds `c`, but no `root`. | COMPOSITIONS §6, first bullet | Write "with these exceptions". Say that the empty and the list document hold no composition `c`, and that the definition that is a text holds no `root`, so no line tells them from a missing composition or a missing root. |

### Should

- **S12.** The K6 line "facts of `__proto__` alone, toString missing" cannot tell a port that finds `toString` on the prototype from a correct one. Both answer `evaluate`, and every fault of the facts does too, so no line of facts can. The line still finds a port that loses the fact `__proto__` and then fails for another reason. Say in section 6 that the names of an object are judged at `compile`, and at `evaluate` only by that line.

### Verdict of the re-check

**Freeze once M7 is fixed.** M7 changes one sentence of section 6 and no line, so it needs no further re-review. P1 to P10 are decided, every finding of this review that was taken is resolved, and no new line fails for a second reason or has an invalid control.
