# Review 1 of the laws of versions and pins, blind

An independent reviewer judged VERSIONS.md version 1 on 2026-12-24, before any build had run a line of `versions.jsonl`. The reviewer is a model session that wrote neither the plan nor its generator.
It judged the plan against docs/rules.md, section "Select and retain a rule version", and against Java's `VersionedRules`, `VersionedPlan`, `RuleFingerprint`, `RuleYaml`, `RuleTypes`, `Kernel`, `VersionSource`, `CompositionSource` and `VersionPinTest`, and `example/versioned-renewal/`.
It ran no build and no generator, and edited no file but this one. It glanced at `generator/version_documents.py` only to see whether a trap of finding 9 is already handled. It judged no Node code.

## Verdict

**Change first.** The canonical JSON of section 3 is exactly Java's, and Q1 to Q5 are each what Java does.
But V3 states a relation for the release that Java breaks, and "another type" is undefined where Java's contract differs from the meaning of a type.
Several laws of V5 to V7 are Java's behaviour where docs/rules.md says nothing, and only five of them are listed; docs/rules.md does not yet state even those five.
The expected answers of H3 and of the V2 variants have no oracle that can compute them as described. The freeze record is missing.
Each fix is small. After the fixes and a person's decisions on finding 3, the plan may be frozen.

## What was checked

- **Canonical JSON.** `RuleFingerprint.java:15-16` orders names by `codePoints()` and `Arrays.compare`, so a shorter prefix comes first. `:59-84` escapes per UTF-16 unit, with `Character.forDigit` giving lowercase hex. Section 3 states this exactly.
- **Release and source.** `VersionedRules.java:50-51` hashes the parsed rule document, and `{"rules", "pins", "schemas"}` with the verified pins and the parsed schema data by name. Section 3 states the formula; V3 then contradicts it (finding 1).
- **Q1 to Q5.** Q1: `RuleYaml.java:43` and `:135`. Q2: no check links a pin to a selector. Q3: `VersionedRules.java:78-79` compares with `successor.pins.get(name)`, which is null. Q4: `:114-115` requires only a non-empty list. Q5: a selector returns a text, so `:43-44` refuses its pin, and `:118` refuses it unpinned.
- **Stages.** Every refusal of `load`, `selector` and `run` is an `IllegalArgumentException` (`RuleYaml.require`; `RuleYaml.read` wraps SnakeYAML's errors at `:50-51`). The one exception reachable from a harness is `Map.copyOf` at `VersionedRules.java:76`, which throws `NullPointerException` on a null predecessor pin. The harness must never pass one.

## Required changes (must)

**M1. V3 states a release relation that Java breaks.** V3 (VERSIONS.md:35) says the release changes "in both cases, since it hashes the schema documents themselves".
Java hashes the parsed schema data, not the text (`VersionedRules.java:30`, `:51`). A change of presentation alone, such as key order, quoting or comments, leaves the release unchanged. V1 (VERSIONS.md:33) says so, which contradicts V3.
A line of V3 that asserts `differs` for the release of a presentation variant would make Java's writer refuse to write the file, or would record a false law.
*Fix:* V3: "The release changes when the schema's data changes, as with a `description`, and stays when only its presentation changes."

**M2. "Another type" in V3 is undefined, and Java's contract differs from what a type admits.** The fingerprint hashes `VersionedRules.contract` (`:157-174`), not the set of values a type admits. Java breaks V3's natural reading in four places:
- `streamable` is true for an array only when its schema holds exactly `type` and `items` (`RuleTypes.java:168`). Adding a `description` to an array schema changes the fingerprint. Changing the text of an existing `description` does not. V3 names `description` as a member "the type does not read".
- `minimum` and `maximum` keep their text (`RuleTypes.java:221-227`, `VersionedRules.java:167-168`). So `48`, `48.0`, `+48` and `4.8E1` give four fingerprints for one bound.
- `minLength` and `maxLength` are parsed to `Integer` and printed back (`RuleTypes.java:229-240`, `VersionedRules.java:169-170`). So `+05` and `5` give one fingerprint. The two kinds of bound behave in opposite ways.
- `required` is sorted by `String.compareTo`, that is by UTF-16 units (`VersionedRules.java:164`), not by code points as member names are. `choices` keeps its order (`:166`). `fields` is a map, so the order of `properties` does not count.

*Fix:* Define "another type" as "another contract", meaning the data of `VersionedRules.contract`. List each of the points above in V3 and in section 3.1. Then V3's groups must hold one line for each point:
- a description added to an array and changed on an array;
- each of the four bound texts, and `minLength: "+05"` against `5`;
- `required` reordered;
- `enum` reordered;
- `properties` reordered;
- `type: [integer, "null"]` against `["null", integer]`;
- `additionalProperties` absent against `"true"`;
- `format` added to an integer;
- a `$ref` to an equal schema;
- a change in another component that the reference does not reach.

The `required` names must include a BMP name above U+D7FF, such as U+FFFD, beside a name beyond U+FFFF. Then UTF-16 order and code point order differ inside the contract.

**M3. The places that docs/rules.md leaves open are far more than Q1 to Q5, and none is stated there yet.** VERSIONS.md:45 says "docs/rules.md states each from this version on". docs/rules.md is unchanged in the working tree, and its section (docs/rules.md:359-415) states almost none of V1 to V7.
docs/rules.md:365 names a hash of "the original exploration" but no form. The three pins of the example constrain only ASCII rules with ASCII keys and no list but `inputs`. So the escapes, the order by code points and the contract form rest on Java's code alone. They are a choice, not a definition.
Each place below takes Java's behaviour and needs a person's decision, recorded in docs/rules.md before the freeze, as LAWS amendment 1 and COMPOSITIONS' M7 did:
1. The canonical JSON, the release formula with `schemas: {}` when there is none, and the source fingerprint (`RuleFingerprint.java`, `VersionedRules.java:50-51`).
2. A fingerprint hashes scalar text, not meaning. White space in an expression, `'é'` against `'\xe9'` in a text literal, and `0` against `0.0` all change a pin.
3. A reference is any input or `returns` text that holds `#` (`VersionedRules.java:153-155`). Only references add `contracts`.
4. The contract form, with the four points of M2.
5. `load` reads every `schema:` document in the YAML subset, referenced or not (`VersionedRules.java:27-31`). docs/rules.md:132 says a schema document is read "only when a reference first names it". The `openapi: 3.1.` check then applies only to a referenced schema (`RuleTypes.java:79`). So an unreferenced document of valid YAML that is no OpenAPI loads, and its data enters the release.
6. `fingerprints` reads schemas lazily from paths (`VersionedRules.java:128-130`, `RuleTypes.java:89-98`). It accepts an unreferenced schema that `load` would refuse.
7. A load checks no selector. `selector(name)` judges a selector only when a run asks for it (`VersionedRules.java:110-121`). A library whose selector is broken loads, and its release is valid.
8. The inputs of the versions are compared by `Map.equals` of `Kernel.Type` records (`VersionedPlan.java:29-30`). Their order does not count, but bound texts, `streamable` and the order of `choices` do.
9. The facts of a run follow the selector's inputs, then the inputs of the *first label* of the enumeration that the selector lacks (`VersionedPlan.java:27-34`). Reordering the selector's labels therefore reorders `facts`.
10. Predecessor pins are compared as exact text and not checked for form (`VersionedRules.java:78`). An uppercase predecessor pin of the right hash is refused.
11. `fingerprints` refuses the whole document when any rule fails to compile. It leaves out a rule without `returns`, even one whose result is a Boolean (`:132-136`).
12. Two versions whose names differ in case alone, such as `V1` and `v1`, run in the interpreter. The generated path refuses them (`CompositionSource.java:62-67`), so H1 cannot hold for both Java paths on such a library.

*Fix:* Replace "None changes what a release may hold beyond Java's present strictness" (VERSIONS.md:45) with this list, and give each item a line and a control. Freeze only after docs/rules.md states each decision.

**M4. The oracle cannot compute H3's answers as described.** Python's standard library has no YAML reader, and the oracle "reads no text it wrote" (VERSIONS.md:59).
`check_example` in `version_documents.py` hand-transcribes only V1 to V3. The `load` of the example needs the release and the source fingerprint. These hash the whole of `rules.yaml`, with its two selectors, templates, anchors and enumerations, and the whole of `openapi.yaml` as data.
*Fix:* State where H3's expected release and source come from. Either transcribe both documents as data by hand, and check the transcription against Java's value once, recorded in the freeze. Or take Java's value, and say that H3's release is then no independent check. State the schema name, `openapi`, that the line passes.

**M5. V2 variants can fail to compile, and the oracle cannot see it.** The oracle has no compiler, yet it writes an expected fingerprint for each variant.
- Renaming a member of a rule either makes it unknown (`RuleCompiler.java:57`: only `result` or the fold members beside `inputs`, `guard`, `derive`, `templates` and `returns`) or breaks every expression that reads it.
- Reordering `derive` can put a use before its definition.
- Changing "a scalar's text by one character" can make `integer` unknown or an expression unparsable.
- Adding a member is refused unless it is `guard`, `derive`, `templates` or an input.

Each such variant is `invalid` in Java while the oracle expects a value.
*Fix:* Name the closed list of changes that keep a rule valid by construction:
- a digit of a constant;
- an operator `<=` to `<`;
- a text literal's character;
- an input renamed together with every use;
- an enumeration input's labels reordered, which changes `choices`;
- `guard` removed, and `derive: []` added, whose meaning is equal while its data differs;
- one space added inside an expression.

The generator must reject an unchanged list, such as a reordering of equal elements. Give V2 lines for a change of an unpinned rule, such as the selector. That change moves the source and the release and no pin.

**M6. V3's oracle is Java, so V3 cannot judge Java, and the file's provenance is unstated.** VERSIONS.md:60 has Java write `expected` for V3. Java then passes V3 by construction, and only the relations judge it. H1 and section 5's "zero differences in Java's interpreter" overstate this.
A V3 `load` line also needs a pins document. Python cannot write one, since a pin of a reference needs the contract.
*Fix:* Say that V3 judges Java only by its relations, and judges Node against Java. Say whether V3 holds `fingerprints` lines only, or whether Java's writer fills in the pins too. Say that Python writes the questions and Java rewrites the file, so the freeze pins Java's file, as COMPOSITIONS.md:69 does.

**M7. No freeze record.** VERSIONS.md:5 speaks of a freeze, but section 4 records nothing.
*Fix:* Record these, as COMPOSITIONS.md:71 and LAWS.md:87 do:
- the sha256 of `versions.jsonl`;
- the sha256 of each of `versions.py`, `version_documents.py`, `version_cases.py` and `version_refusals.py`;
- the Python version;
- the commit of Java that wrote the V3 answers.

Also record that Node's `fingerprint.ts`, `rule-fingerprint.ts`, `versioned-rules.ts` and `versioned-plan.ts` appeared in the working tree minutes after VERSIONS.md (10:52 against 10:54 UTC). Record that the generator was not written from them.

**M8. Each refusal needs a control, and must fail for its labelled reason alone.** VERSIONS.md:66 says "changes one control in one place" but does not require the control as a line, nor that the refusal holds no second reason (COMPOSITIONS review 1, M1).
*Fix:* Give every refusal of V5 and V6 a control line that gives a value. Design each refusal so that a port without that one check would accept it:
- Not 64 lowercase hex digits: use the uppercase form of the true fingerprint.
- Pin is not the fingerprint: use another well-formed fingerprint.
- Rule does not return a Boolean: pin an integer rule with the hash of its mapping, which the oracle can compute.
- Missing predecessor: use a name that the successor holds as an unpinned rule, beside one it lacks (Q3).
- Selector refusals:
  - a label that is a rule but unpinned;
  - versions equal but for one bound text, `0` against `0.0`;
  - a shared input of another enumeration order;
  - with a control: versions with the same inputs in another order, which Java accepts (item 8 of M3).

## Changes that should be made (should)

**S1. Make the order of a run's answer testable.** VERSIONS.md:41 compares load and `fingerprints` answers as objects, but does not say how a run's answer is compared.
If it is also compared as an object, V6's order of facts is untested. *Fix:* Compare a run's answer as canonical text with order, as LAWS.md:104 does. Draw versions whose inputs stand in different orders, and selectors that share version inputs, as `existingAgreement` does, so item 9 of M3 is reached.

**S2. Selectors must read more than `day`.** The drawn form `'A' if day < 100 else 'B'` (VERSIONS.md:59) never shares an input with a version. Then the check of a shared type (`VersionedPlan.java:31-34`) and its removal of duplicates are never reached by a value. Draw one selector in three that reads a version input, and one with three or more labels.

**S3. Lone surrogates and the alphabet.** U+007F and U+FFFF are refused raw by `RuleYaml.java:66-70`. They reach a scalar only through a double-quoted escape, which `version_documents.py` writes. Section 4 should say so.
LAWS.md:48 admits a lone surrogate in a literal. A YAML escape `"\ud800"` gives one in the scalar in both readers. Add it to the alphabet of texts and of schema property names.
Where it is no escape, the generator must hold an astral character as one code point, never as two surrogates, or Python's code point order breaks. It should assert that.
For code point order against UTF-16 order, a mapping must hold a BMP name above U+D7FF beside an astral name. Require both in one mapping, rather than names "among" the four.

**S4. JavaScript traps that no line reaches.** Add names that a plain object of JavaScript mishandles:
- a rule, a pin, a predecessor pin and a schema property named `__proto__`, which the grammar of names admits;
- a property named `constructor`, and one named `1` beside `a`.

Add a schema whose `required` holds U+FFFD and an astral name. There the default sort of JavaScript is right, while for member names it is wrong (M2).

**S5. Bounds of the YAML subset in the presentations.** An anchor for every mapping of two members or more (`version_documents.py`, `anchor_of`) can pass 50 aliases to collections in a large library. Java then refuses it (`RuleYaml.java:47-48`). Cap the aliases at 50, or count them, and add one line at 51 with its control.
Section 4 should state that flow collections and quoted scalars stay on one line, and that no raw tab is written, since `RuleYaml.java:89-95` refuses them.

**S6. The generated path.** COMPOSITIONS.md:125 leaves "a single rule with 2,500 inputs" that javac refuses "for the step of versions". VERSIONS.md does not take it up. Decide it, or list it in section 6.
State whether the 2-second bound covers the generation and compilation of the class, or only `run`. A javac run per library will rarely end within 2 seconds.
Name the class of the generated selector, and exclude a library whose rule names clash in case (M3, item 12), or count it apart.

**S7. Report the shares.** Report per law the share of `invalid` lines and their stages. For runs, report how often each label is selected, and how often a fact lies on each side of each threshold, as LAWS §5 does. Check the one-in-eight shares of VERSIONS.md:67 in the generator. `require_counts` must raise, not `assert`, since `python3 -O` skips an assertion.

**S8. V7 and `fingerprints` lines.** The Java API takes paths (`VersionedRules.java:128`). State how a line's `documents` map to them, and that `pins` and unknown documents are ignored there.
Add lines that are `invalid` at `compile`:
- a rule that fails to compile;
- a reference to a schema that is not given.

Add one that gives a value:
- an unreferenced schema that `load` would refuse (M3, item 6).

**S9. V4 details.** Add these lines:
- predecessor pins `{}`, which are accepted;
- an uppercase predecessor pin, which is refused;
- a predecessor pin naming a selector, which is refused as missing.

The harness must reject a null pin before it calls Java, or Java's `NullPointerException` at `VersionedRules.java:76` counts as a difference.

**S10. Claims beyond the evidence.** Q3 speaks of "a new chain of trust". docs/rules.md:434 says authenticity rests on externally retained identifiers and access control. Section 6 should say:
- a pin detects a change only against a pin kept outside the release, and it is no signature;
- a selector's applicability, such as its day thresholds, is not checked beyond the drawn integers;
- a run judges only the drawn rules, not the example's `existingAgreement` with its templates and enumerations, unless lines of it are added.

For a medical setting, the example's selectors should run on a grid of facts, as `composition-renewal.jsonl` does for compositions.

## What the plan does well

The canonical JSON is stated exactly, with the UTF-16 escape and the order by code points. The order of failures never decides an answer, since every refusal of a load is at `compile`. Q1 to Q5 are each true of Java. The rule that a version not selected does not run is tested from the side that matters: one run in eight fails such a version and must still answer.

## Re-check of version 2

The same reviewer re-checked VERSIONS.md version 2 on 2026-12-24, blind as before. It read the five generator files, the Java test files `VersionAnswers.java`, `VersionCasesTest.java` and `WriteVersionAnswers.java`, the change to `VersionedRules.java`, the new text of docs/rules.md, and Node's harness `node/rules/test/version-cases.ts`. It read no Node source and ran no build.
It ran `versions.py` on a copy of the generator outside the repository. With Python 3.13.18 the run gave `versions.jsonl` byte for byte, sha256 `a8c0ac7f804151048244e18d4f224311d45ed5d08e8a94a874f44b62f7e10f59`, with 1,655 lines. It also gave `version-contracts.jsonl`, sha256 `eea9851fdf82839f0ec9f0cf32ce9ef57bee9b40c6df675217bf93d256c40aad`, with 602 lines.
It checked every document of every line that expects a value against the admitted characters, `\/` and a lone carriage return of `RuleYaml`; none breaks them.

### The findings of review 1

| Finding | State | Evidence |
|---|---|---|
| M1 release of a presentation | Resolved | V3 (VERSIONS.md:37) now says the release stays when only the presentation changes; `version_contracts.py:101` states `same` for it. |
| M2 contract, not type | Resolved | V3 and P4 define the contract. `version_contracts.py:100-131` holds every point: an array's description changed against added, four bound texts, `+05`, `required` with U+FFFD and an astral name, enumeration, properties and a `$ref`. |
| M3 open places | Resolved in text; decision pending | P1 to P12 cover the twelve items. docs/rules.md:367-377 states them. The person's decision is still on a card, and VERSIONS.md:47 makes it a condition of the freeze. |
| M4 the example | Resolved | H3 (VERSIONS.md:20) takes the release, the source and the runs from Java's interpreter, and judges Node only. |
| M5 V2 changes | Resolved | `version_cases.py:73-123` holds a closed list of six changes, each valid by construction, and refuses a change that leaves the data unchanged. |
| M6 Java as oracle of V3 | Resolved in text, not in fact | H1b and VERSIONS.md:71 say so. But the file is not answered (N2), and the check of relations is weak (N3). |
| M7 freeze record | Partly resolved | VERSIONS.md:5 records that the Node code came after version 1. Section 4 still lists no record: the sha256 of both files and of the six generator files, the Python version, and the commit of Java. |
| M8 controls | Resolved but for one line | Each refusal of `version_refusals.py:40-143` has a base line and changes one place. The pin in capitals and the pin of a number are designed as asked. The exception is S11 below. |

### New required changes (must)

**N1. No line can tell the order of facts from an echo of the input.** V6 (VERSIONS.md:40) and P9 claim an order of facts. But `draw_facts` (`version_draws.py:128-129`) builds the facts in `fact_order()`, which is the expected order. All 482 run lines that give a value give their facts in exactly that order.
The example's runs (`version_contracts.py:167`, `:170-173`) do too, since `newAgreement` and `existingAgreement` declare their inputs in the order the line writes them.
A port that copies the facts of the request in their order passes every line, so P9 is untested.
*Fix:* Shuffle the members of `facts` in each line, keeping `expected` in the order of P9. Assert in the generator that at least half of the value lines give their facts in an order other than the expected one.

**N2. `version-contracts.jsonl` is not answered.** The file in the working tree holds 602 lines with `relation` and neither `expected` nor `invalid`. Its sha256 equals the generator's fresh output above.
So `WriteVersionAnswers` has not run on it, and no stated relation has been checked against Java. `VersionCasesTest.theGeneratedClassAnswersTheLinesThatJavaWrote` would fail at `expectedOf` (`VersionAnswers.java:32`).
*Fix:* Run `WriteVersionAnswers`. Then check its answers blind before the freeze: that no V3 line is invalid by accident, and that the example's fingerprints equal `pins.json`. The freeze must pin the answered file.

**N3. A `differs` relation passes when either line is refused.** `checkRelations` (`WriteVersionAnswers.java:53-66`) takes a missing member as not the same. A variant that Java refuses at `compile` therefore satisfies every `differs`, such as a bound text that Java would not read.
For H3, the writer checks no relation at all. A refusal of the example's load would be recorded as its expected answer.
*Fix:* Require every V3 line and every H3 `fingerprints` and `load` line to give a value, unless the generator states its stage. Check `differs` only between two values. Require the H3 candidates to equal `example/versioned-renewal/pins.json`.

### New changes that should be made (should)

**S11. P5's refusal fails as no YAML at all.** "a schema document that is no YAML of the subset" (`version_refusals.py:50`) and its V7 twin (`:187-188`) hold `a: [b`, which no YAML reader accepts. A port that parses an unreferenced schema with a lenient YAML reader, but skips the subset's checks, still refuses it.
*Fix:* Use a document of valid YAML that leaves the subset. Examples are a quoted scalar over two lines, a raw tab inside quotes, or 51 aliases to a collection. Keep `a: [b` as a second line.

**S12. P12 covers versions only.** `VersionSource.write` also generates the selector's class (`VersionSource.java:25-26`), so a selector `pick` beside a version `Pick` still clashes in the generated path. The interpreter would run it, and `VersionedRules.java` checks only the labels against each other.
*Fix:* Extend P12 to the selector's name with its labels, in Java, Node and docs/rules.md, and add a line. Or exclude the case in section 6.

**S13. `fingerprints` of documents refuses a `pins` document, but nothing states or tests it.** `VersionedRules.fingerprints(Map)` refuses every document other than `rules` and `schema:<name>`. In Node the same refusal stands in the harness (`version-cases.ts:51-61`), not in the build, so Node's own behaviour is never judged.
*Fix:* State it in V7. Move the check into Node's build, or let the harness pass every document. Add a line of `fingerprints` with a `pins` document, refused at `compile`.

**S14. Relations that docs/rules.md now decides are left unstated.** These variants carry only the release relation (`version_contracts.py:116-123`):
- `null` first in a nullable type;
- `additionalProperties: true` written;
- `format` added;
- a `$ref` to an equal schema.

`RuleTypes.java:156-159`, `:183` and `:146-150`, and the annotations of docs/rules.md:145, each give the same contract. So no line judges Java on them.
*Fix:* State `same` for the candidates of these four, or name in section 6 each place that only Node is judged on.

**S15. The Java harness stops on a crash.** `VersionAnswers.untimedAnswerOf` catches only `IllegalArgumentException`, and `generatedAnswerOf` rethrows any other cause (`VersionCasesTest.java:104-112`). One uncaught error ends the whole run. Section 5 says every line runs and a crash is a difference. Node's harness records it as `crash:` (`version-cases.ts:98`).
*Fix:* Catch every other `Throwable` per line as `crash: ...` in both Java paths.

**S16. A third of the runs cannot show a selection.** 162 of the 482 runs that give a value come from libraries of the one label `Only`, since one draw of labels in five holds a single label (`version_draws.py:9`). Q4 needs four lines, not a third of V6.
*Fix:* Draw `["Only"]` rarely. Report in section 5's shares how many runs each library of two or more labels gives on each side of each threshold.

**S17. The lines of P2 count under V1.** The five forms of `text_not_meaning_lines` expect distinct fingerprints, which is the opposite relation to V1's. Label them `P2`, or count them apart from V1's 400.

### Verdict of the re-check

**Change first.** M1, M2, M4, M5 and M8 are resolved, and M3 waits only on the person's decision. These must be done before the freeze:

1. N1: shuffle the facts of every run line, so P9 is tested.
2. N2: answer `version-contracts.jsonl` by Java, and check the answers blind.
3. N3: let no refused line satisfy a relation, and check the example's fingerprints against `pins.json`.
4. M7: add the freeze record to section 4.
5. The person decides P1 to P12 on the card, and docs/rules.md keeps the decision.

S11 to S17 should be done in the same change. After that, a short re-check of the answered file, and of the facts' order, may freeze the plan.

## Re-check of version 3

The same reviewer re-checked VERSIONS.md version 3, as committed in `397b31d`, on 2026-12-24. It read the generator, the Java test files and Node's harness. It read no Node source and ran no build.
It ran `versions.py` on a copy outside the repository with Python 3.13.18. The copy's `versions.jsonl` equals the repository's byte for byte: 1,657 lines, sha256 `60c4dfa3df67b7cc4a586198daa911f2c5a2d562789db28040f49e5b31d666cf`.
The repository's `version-contracts.jsonl` (sha256 `f357885c7b4a286f117cc6475e89e2b7d7e702f7d08ebd0e81c5102852086d15`) differs from the copy's unanswered file only in the members `expected` and `invalid`. With those two members removed, all 602 lines equal the generator's questions.

### What was checked

- **N1, resolved.** In 340 of the 474 run lines that give a value, the facts stand in an order other than the expected one; in all 197 runs of the example that give a value they do too. Every line's facts hold the same names as its expected facts.
- **N2, resolved.** Every one of the 602 lines holds `expected` or `invalid`:
  - Every V3 line and both H3 lines of `fingerprints` and `load` give a value.
  - Of the example's 348 runs, 197 give a value and 151 are refused at `evaluate` by a guard.
  - The reviewer's own check, which shares no code with `WriteVersionAnswers`, finds each of the 504 stated relations between two values present on both lines, and finds that every one holds.
  - The example's candidates equal `pins.json`, and so do the pins of its load.
  - The example's runs reach every one of V1, V2 and V3 under both selectors, each with `allowed` true and false.
- **N3, resolved.** `WriteVersionAnswers.checkRelations` refuses a V3 or H3 `load` or `fingerprints` line without a value. It compares a relation only between two values and checks the example's candidates against `pins.json`.
- **S11, resolved.** The two P5 refusals and their V7 twin hold `a: 'b\n  c'`, valid YAML that `RuleYaml.checkLines` refuses.
- **S12, resolved.** `VersionedRules.selector` folds the selector's name with the labels. Two lines name a version `Pick` beside the selector `pick`, refused at `compile`.
- **S14, resolved.** The four variants state `same` for `Plain`, `Fit` and `Flagged`, and Java's answers keep it.
- **S16 and S17, resolved.** One-label libraries give 6 of the 474 run values. The five forms of P2 are lines of V2.

### What is left (should)

- **S13 is not done.** V7 (VERSIONS.md:41) still does not say that `fingerprints` of documents refuses a document other than `rules` and `schema:<name>`. No line holds a `pins` document in a `fingerprints` call. Node's harness, not its build, still makes that refusal (`version-cases.ts:51-61`).
  No line can show a difference here, so this does not block the freeze. It should be stated in section 6 or fixed in the first amendment.
- **S15 is half done.** The interpreter's path records a `RuntimeException` or a `StackOverflowError` as `crash:` (`VersionAnswers.java:71-73`). The generated path still rethrows any cause other than `IllegalArgumentException` (`VersionCasesTest.java:108-111`), so one such crash ends that test instead of being one difference among all.
  This should be fixed before the run. It changes no line.

### The freeze record

An Amendment 1 written at the freeze, as COMPOSITIONS.md did, is sufficient, and the reviewer does not need it earlier.
It must name:
- the two sha256 above;
- the sha256 of each of the six generator files;
- Python 3.13.18;
- `397b31d`, the commit whose `VersionedRules` wrote the answers.

If any of these differs at the freeze, the answered file must be checked again.

### Verdict of the re-check

**Freeze**, once the person has decided P1 to P12 on the card, as VERSIONS.md:47 requires, and Amendment 1 records the hashes above. N1, N2, N3 and every must finding of review 1 are resolved. S13 and S15 are small and change no line. They should be fixed or named in the first amendment.
