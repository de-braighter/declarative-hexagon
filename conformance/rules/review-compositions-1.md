# Review 1 of the laws of compositions and their generator, blind

An independent reviewer judged COMPOSITIONS.md version 1 and its generator on 2026-12-24. The reviewer is a model session that had not written either.
It judged them against docs/rules.md, section "Compose complete rules", and LAWS.md. It read Java's `RuleComposition`, `Kernel`, `RuleYaml`, `RuleTypes` and `CompositionSource` only to name where a law takes Java's behaviour.
It ran no build on `compositions.jsonl` or on any line of it, read no code of Node, and edited no file but this one.

## Verdict

**Change and re-review.** The oracle is right on every line that the reviewer recomputed, which is all 1,724 of them, and the file is deterministic.
But six of the 17 refusals of K5 would still be refused if their labelled check were missing. One sentence of K7 has no case, and no run line holds a rule that the root does not reach.
Type equality, the heart of linking, is judged only between `integer` and `number`. Several laws take Java's behaviour where docs/rules.md is silent, and they are not listed for a person.
Each fix is small. After the fixes, and a person's answers to M7, the file may be frozen.

## What was checked

- **Determinism.** A fresh run of `generator/compositions.py` with Python 3.13.18 rewrote the checked-in file byte for byte: sha256 `cdff5d740d1215b16b53fcbbdee24951de5e1f15931a406b0ee94fa5d59dc3af`.
- **Counts.** 1,724 lines: 1,023 values, 565 invalid at `evaluate`, 136 invalid at `compile`. By law: K1 700, K2 300, K3 200, K4 200, K5 144, K6 80, K7 100. They match section 4.
- **Recomputation.** The reviewer wrote its own checker, outside the repository, which imports nothing from the generator.
  It composes each YAML document to nodes with every scalar kept as text and refuses a key twice. It parses every guard and result by the grammar of LAWS.md 3.1, with signs, products tighter than sums, comparison and the conditional.
  It links by docs/rules.md with a depth-first walk from the root, binds facts through `Decimal`, checks inputs, guards and `returns`, and divides exactly.
- **Result.** All 1,724 answers agree: every value, every stage, and every K2, K3 and K4 pair. The order of failures never decides an answer, since every failure of a rule is `invalid` at `evaluate`.
- **Reasons.** For each K5 and K6 line the checker lists every reason of refusal that holds, reading the documents leniently so that each check is seen apart. Every refusal holds its labelled reason. Six hold a second one (M1).
- **Controls.** All 8 controls of K5, all 10 of K6 and all 50 of K7 give a value. No control is invalid by accident.

## Required changes (must)

| # | Finding | Where | Example | Fix |
|---|---|---|---|---|
| M1 | Six refusals of K5 also fail for a second reason. A port that lacks the labelled check still answers `compile`, so the case cannot find it. Section 6 says the controls narrow this; for these six they do not. | `composition_refusals.py:80-106` | "a root that is no rule" (`k1410`): no rule is reachable, so `f0` and `f1` are also unused. "a composition without inputs": `f0` and `f1` become inputs that are neither fact nor rule. "inputs that are no list": a port that reads `inputs: f0` as `[f0]` fails on `f1`. "a composition name that is no name": the document holds `1c`, but the line runs `c`, which is absent. "an input name that is no name": `f-9` is also read by no rule. "a document of no compositions": `c` is absent too. | Root: use `inputs: []`. Inputs missing and inputs no list: use a control whose root reads no fact (`k: {inputs: {}, result: "1"}` with `inputs: []`), and a one-fact control for `inputs: f0`. Add `inputs: {f0: x, f1: y}`, whose keys a lenient port would take as the list. Composition name: put a valid `c` beside `1c`, so only the name check refuses. Input name: a fact name that is no name can never be read, since a rule input is checked by the same grammar; drop the line or say in section 6 that it equals "unused". Empty document: say in section 6 that it cannot be told from a missing composition. |
| M2 | Section 5 does not say what a crash is. A port without the cycle check overflows its stack on "a rule that reads itself". A harness that counts every thrown error as `invalid` at `compile` passes it. | COMPOSITIONS §5 | `self_cycle` at `composition_refusals.py:44`; Java's `Linker.visit` and any port recurse. | State that only a refusal of the language counts as `invalid`. An uncaught error, a stack overflow or a time-out is a difference. Take the bound of LAWS 3.3: a line must end within 2 seconds in each build. |
| M3 | No line that runs holds a rule that its root does not reach. K1 speaks of "each rule that the root reaches", and the K1 draw makes every rule reachable. A port that links or runs the whole library passes every case. Only K4's composition `first` leaves rules out, and no line runs it. | `composition_draws.py:24-51`, `composition_cases.py:96-116` | All 700 K1 lines. | Add lines whose library holds rules beside the graph that the root does not reach: one that would fail at `evaluate`, one without `returns`, one that reads a name nobody lists, one that reads a listed fact as the other type. Each gives the value of the reached graph. Add the refusal "a listed fact is named like a rule the root does not reach", which Java refuses (M7, item 2). |
| M4 | Java's `compile` reads the whole composition document and refuses it if any composition fails to link. No law states this, and no line tests it. A port that links only the composition it runs passes every case. | COMPOSITIONS §3 K5; `RuleComposition.compile` | K4 places a valid `first` before `c`, but never an invalid one. | A person decides (M7, item 1). Then state it in K5, and add a refusal: a valid `c` beside a `d` whose root is unknown, with the control without `d`. |
| M5 | The last sentence of K7, "inside one rule a conditional stays lazy", has no case. No quotient stands inside a branch of any conditional in the file. | `composition_draws.py:16-21`, where a choice wraps a sum, never a quotient; `composition_cases.py:119-131` | The reviewer found no result text that holds a quotient inside a branch. | Add pairs to K7: a root `f1 if f0 > 0 else (f1 / (f0 - f0))` with `f0 > 0` gives a value. Its side with `f0 <= 0` fails. Add a dependency whose untaken branch divides by zero, which gives a value too. |
| M6 | Linking compares types exactly, "including constraints", but the generated cases compare only `integer` and `number`. The renewal file holds 5,760 lines, all values, so no refusal of a record, an enumeration or a bound is judged anywhere. Java's equality is the record `Kernel.Type`'s, with choices a port will likely not copy. | `Kernel.java:132-140`, `RuleTypes.java:164-168`, `:221-227`; `composition-renewal.jsonl` | Java ignores the order of a record's fields, since `Map.equals` does, but the order of labels of an enumeration counts. It compares `minimum` and `maximum` as text, so `0` and `0.0` differ. An array is `streamable` only when its schema has exactly `type` and `items`, so a `description` on one side refuses the link. `required`, `nullable` and `additionalProperties` count. | A person decides each point (M7, item 9). Then add a hand-written file of linking cases with Java as oracle, as `schemas.jsonl` is: each refusal with a control that differs in one place, for records, enumerations, bounds, nullable fields, arrays with an annotation and a schema reference against the same schema inline. Until then section 6 must say that H3 judges no refusal. |
| M7 | Section 3 says docs/rules.md decides every dispute, but several laws take Java's behaviour where docs/rules.md is silent. The file lists none of them, so no person has decided them. | COMPOSITIONS §3 | See the list below. | List each place in section 3. A person decides it by an amendment of docs/rules.md before the freeze, as LAWS amendment 1 did. |
| M8 | Many K4 pairs cannot show a fault of order. In 49 of 100 pairs both sides are `invalid` at `evaluate`, and every failure gives the same answer. 16 pairs hold one rule, 20 keep the order of the rules, and in 7 the rule text does not change at all. | `composition_cases.py:96-116` | `k1300` and `k1301`: seven rules, both `evaluate`. | Redraw until the drawn side gives a value, holds at least three rules, and the shuffle moves the rules. Write each of the four changes as its own line beside the line that moves all four, so a fault names its change. |
| M9 | Section 4 says each tree is written "with every part in parentheses, so precedence decides nothing". That is false: a sum's terms stand bare, so precedence decides `*` against `+`, and comparison against the conditional. | `composition_graphs.py:51-63`; COMPOSITIONS §4 | `k0000`: `f0 + (-3) * r0 + (-2)` and `((-3) * r1 + (1)) if r1 > (-3) else (r1 + (1))`. | Say what is true: coefficients, constants, operands of a quotient and branches stand in parentheses, and a product binds tighter than a sum, as LAWS 3.1 states. Or wrap each term. A line above the amendments cannot be corrected after the freeze. |
| M10 | The file says what a freeze records for neither data file. The renewal file now exists, written by Java, but section 4 does not say how its facts `signed`, `previousCapCents` and `manual` arise. The renewal facts of `cases.jsonl` hold none of them. | COMPOSITIONS §4; `WriteCompositionRenewal.java` | `signed` is `line % 3 != 0`, `previousCapCents` cycles through 10000, 9000, 8500 and 8000, and `manual` is `line % 5 == 0`. The 720 facts come from three libraries, `renewal`, `renewal15` and `renewal20`, 240 each. | Add a freeze bullet as LAWS §4 has: the sha256 of both files, of each generator file, the Python version, and the commit of Java that wrote the renewal file. State how the three facts are derived and that the facts span three libraries. Today the renewal file's sha256 is `afad360948be7f02564c3ad6a48f79e21e72f34a04994df1133d79a2756857bb`. |

### The places of M7

Each law below takes what Java does. docs/rules.md says nothing about it, or says it in a way that leaves room.

1. A composition that fails to link refuses the whole document, and every composition in it (`RuleComposition.compile`).
2. A listed fact must not be named like any rule of the library, even one that the root does not reach (`Linker`'s constructor). docs/rules.md says the namespace is shared "within each composition", which may mean only the rules it reaches.
3. A fact listed twice is refused. docs/rules.md does not name it.
4. Two rules that read one fact as two types are refused. Java takes the type of the first reader and compares the rest with it.
5. A definition must hold exactly `root` and `inputs`, `inputs` must be a list, and the document must hold one composition at least.
6. A composition's name and each fact's name follow the grammar of names, with keywords, functions, `acc` and `item` refused.
7. A composition document is read in the YAML subset of a rule document. docs/rules.md states the subset for rule and schema documents only.
8. Every refusal of K6 comes at `evaluate`, since Java binds facts when the composition runs.
9. Type equality is the equality of `Kernel.Type`, with the choices of M6.
10. The generated path refuses two rules whose names differ in case alone, such as `a` and `A`, since their classes clash (`CompositionSource.add`). The interpreter runs them. The two Java paths then disagree, so H1 cannot hold for such a library.

## Changes that should be made (should)

- **S1. Too many K1 graphs fail.** 323 of 700 K1 lines are invalid: 155 by `returns`, 138 by a guard and 30 by division. An invalid answer hides every value that was computed before it.
  Fix at `composition_draws.py:45`: draw guard limits lower, and draw `returns: integer` less often over a quotient. State the share of invalid answers per law, and report it in the measure, as LAWS §5 does.
- **S2. Some K3 pairs do not depend on the shared rule.** In 12 of 100 pairs `b1` and `b2` draw one coefficient and one constant, so `d` is 0 whatever `a` gives. 7 more pairs are invalid on both sides.
  Fix at `composition_cases.py:70-71`: redraw until the two bodies differ, and until the pair gives a value.
- **S3. Facts are never fractions.** Every fact is an integer from -6 to 6, so no fact of type `number` is a decimal. An integer is also never written as `3.0`, `-0` or `1E+1`, which L11 admits.
  An integer check on a fact can then fail only in K6's one line per round. Draw some `number` facts as decimals, and give K6 controls of `3.0`, `-0` and `1E+1` for an integer.
- **S4. Documents that no line reaches.** These need a line each, with a control:
  - a composition document that is a list, a text or empty, and a definition that is no mapping, such as `c: r0`;
  - `root` as a list, and an entry of `inputs` that is no text, such as `[[f0]]`;
  - `inputs: []` with a root that reads no fact, which gives a value;
  - `inputs` written before `root`;
  - an alias in the composition document, as `example/renewal/compositions.yaml` uses, and 51 aliases to a collection;
  - a merge key `<<`, which a reader of YAML 1.1 may apply and Java's composer keeps as a key;
  - a composition document that leaves the YAML subset, such as a raw tab.
- **S5. Rules beyond sums.** A rule with `derive`, a template, a fold, a Boolean, a text, an enumeration or a record result reaches a composition only through the renewal file. Add a few of each to K1's draw, or say so in section 6.
- **S6. Size.** Java links by recursion and generates one method `run` with one line per rule. A long chain, such as 5,000 rules, may overflow the stack or pass javac's limit of 64 KiB for a method.
  docs/rules.md states no bound for a composition. Add one, as BOUNDS.md does for documents, with a line at the bound and one past it.
- **S7. The law K2 leaves out a condition.** Inlining keeps the answer only when `b` reads each input of `a` with `a`'s type, since otherwise an integer check moves. The generator keeps it, as every type in K2 is `number`, but the law does not state it. Add it to K2.
- **S8. The generator has no oracle for linking.** The answers of K5 and K6 are set by hand. Add a small checker that names every reason of refusal of a line. Then assert that each refusal holds exactly its labelled reason and each control none, so M1 cannot return.
  `require_counts` uses `assert`, which `python3 -O` skips; raise instead.
- **S9. K7 uses one kind of failure.** Every failing dependency divides by zero. Add a false guard and a fraction for `returns: integer`. Add a dependency that the root lists among its inputs but does not use in its result, which K1 holds only by chance, as in `k0000`.
- **S10. Names shared.** No valid line holds a composition named like a fact, or a rule named like the composition while the root is another rule. Add one of each.

## Small things (nit)

- **N1.** The labels `control 0` to `control 7` stand in both K5 and K6. Prefix them with the law, since labels are frozen with the file.
- **N2.** Section 4 says a rule draws 1 to 3 inputs. The root reads every rule and fact that nothing else reads, and another rule may add an unread fact, so a rule reads up to 7. Say so.
- **N3.** 95 of the 700 K1 graphs hold one rule, which tests no linking. Say so, or draw 2 to 7 rules.
- **N4.** Section 6 says "the control of each round narrows this". After M1 it should name the refusals that a control cannot separate.

## What was found sound

- The oracle's arithmetic, its integer checks of inputs and results, its guards, and division by zero. An independent parser of the printed texts gives every answer.
- The printed text means the tree: coefficients and constants in parentheses with their signs, quotients wrapped, and conditionals with their branches wrapped.
- K2's substitution writes `a`'s body in parentheses with its coefficient, so a conditional in `a` stays lazy inside `b` as it does inside `a`.
- K1's draw reads every fact and reaches every rule, with no cycle. The types of facts agree between readers, and every result is read as its `returns`.
- Every refusal of K6 differs from its control in one place, and fails for its labelled reason only.
- The laws K1, K3, K6 and K7, except the parts named above, follow from docs/rules.md. "The linker provides intermediate results and executes each reachable rule once per request. Every rule performs its input, guard and result checks."

## What this review does not claim

It does not claim that the laws are complete, nor that either build is right. It judged no line against a build.
The reviewer's checker lies outside the repository and is not part of the freeze.
It read Java's source only to name the choices of M6 and M7. It did not judge whether Java implements docs/rules.md.
