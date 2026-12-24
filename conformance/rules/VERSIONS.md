# Laws of versions and pins, stated before the run

This file is a pre-registration, as [LAWS.md](LAWS.md) is one for single rules and [COMPOSITIONS.md](COMPOSITIONS.md) for compositions. It states what both builds must keep when they fingerprint a rule, check the pins of a release, keep the pins of a predecessor and run a version selector. It states how the cases are generated, what is measured, and when a run fails.
Version 1 was written on 2026-12-24, before any build had run a line of `versions.jsonl`. An independent review judged it blind ([review-versions-1.md](review-versions-1.md)); version 2 took in its required changes, and this is version 3, which takes in those of its re-check.
Node's `fingerprint.ts`, `rule-fingerprint.ts`, `versioned-rules.ts` and `versioned-plan.ts` were written from Java's sources in the minutes after version 1. The generator was written from this file and docs/rules.md, not from them, and shares no code with them. Before the freeze no build runs a line of `versions.jsonl`; Java's interpreter writes the answers of `version-contracts.jsonl`, as section 4 says.
From the freeze of section 4 on, a change is an amendment at the end of this file, with its date and reason. A line above the amendments must then not be rewritten.

## 1. The question

Does the Node.js kernel compute the fingerprints and the release of a versioned rule library, check its pins, and select and run a version exactly as the Java kernel does?

An answer is a value as canonical JSON text, or `invalid` with its stage, as LAWS.md §1 defines it. `compile` covers reading the documents, compiling the rules, checking the pins and the predecessor's pins, and checking the selector. `evaluate` covers binding the facts and running the selector and the selected version.
"Java" means `VersionedRules` and `VersionedPlan.run` of the interpreter, and for a run also the class that `VersionSource` generates.

## 2. Hypotheses

- **H1.** On every line of `versions.jsonl`, Node and Java give the answer of the oracle.
- **H1b.** On every line of `version-contracts.jsonl`, Node and the class that `VersionSource` generates give the answer that Java's interpreter wrote. There Java is judged only by the relations of V3, not by an independent value.
- **H2.** The laws of section 3 hold in both builds on these lines.
- **H3.** The fingerprints of the example `example/versioned-renewal` are the three pins of its `pins.json`, in both builds. Its release, its source fingerprint and its runs come from Java's interpreter and judge Node only.

## 3. The laws

docs/rules.md, section "Select and retain a rule version", states versions and decides every dispute. A versioned library is a set of documents: `rules`, a rule document; `pins`, a mapping from a name to a fingerprint; and `schema:<name>`, an OpenAPI document that a rule references as `<name>#<path>`.

The fingerprint of a rule is defined by the fingerprints that the example already pins. docs/rules.md says that "the scalar predicate hashes match the original exploration", so Java's form is the definition and not a choice:

- The rule's mapping is read as a rule document is read: every scalar stays its text, aliases are expanded, and a mapping keeps its members.
- **Canonical JSON.** A text is written in double quotes. `"` and `\` are escaped by a backslash; backspace, form feed, line feed, carriage return and tab as `\b`, `\f`, `\n`, `\r` and `\t`. Every other UTF-16 code unit below U+0020 or above U+007E is written as `\u` and four lowercase hex digits, so a character beyond U+FFFF is written as its two surrogates. A list keeps its order. A mapping's members are written sorted by the code points of their names, not by UTF-16 code units, with no white space.
- **Hash.** The fingerprint is the SHA-256 of the canonical JSON's UTF-8 bytes, in lowercase hex.
- **Contracts.** A rule whose `returns` or an input names a schema reference is fingerprinted as `{"rule": <the rule>, "contracts": <contracts>}`, where `contracts` maps `input:<name>` and `returns` to the resolved type of each reference, in the form of `VersionedRules.contract`. A rule without a reference is fingerprinted as its mapping alone.

| Law | Statement |
|---|---|
| V1 Presentation | Two rule documents that read to the same data give each rule the same fingerprint, and the same release with the same pins and schemas. Key order, block or flow style, plain or quoted scalars of the same text, anchors and aliases, comments, blank lines and indentation change nothing. A fingerprint hashes scalar text, not meaning: an added space in an expression, `'é'` against `'\xe9'`, or `0` against `0.0` each change a pin (P2). |
| V2 Sensitivity | A change of the closed list of section 4 changes that rule's fingerprint and the release, and no other rule's fingerprint. A pin of the rule before the change then makes the load `invalid` at `compile`. A change of a rule that is not pinned, such as the order of a selector's labels, moves the release and no pin. |
| V3 Contracts | A rule's fingerprint changes when a schema it references resolves to another contract, the data of `VersionedRules.contract` (P4), and stays otherwise. The release changes when a schema's data changes, also in a member that no contract reads, and stays when only its presentation changes. |
| V4 Continuity | A load with the pins of a predecessor is accepted when each of those names is pinned in the successor with the same fingerprint; new pins may be added. It is `invalid` at `compile` when a predecessor's name is missing or its fingerprint differs. |
| V5 Pins | A load is `invalid` at `compile` when the documents lack `rules` or `pins`; hold a document other than `rules`, `pins` and `schema:<name>`, or `schema:` with an empty name; when a document leaves the YAML subset, a schema document too, referenced or not (P5); when `pins` is empty, or a pin is no text, or not 64 lowercase hex digits; when a pinned name is no rule, or its rule does not return a `boolean` that is not nullable; or when a pin is not the rule's fingerprint. A rule that is not pinned is not judged by the pins, and a load judges no selector (P7). |
| V6 Selection | A selector must return a closed enumeration of texts that is not nullable, each of whose labels is a pinned rule. Every version of the enumeration must take the same inputs, of equal types, and an input that the selector shares with them must have the same type; else `invalid` at `compile`. Two versions, or a version and the selector, whose names differ in case alone are refused at `compile` (P12). A run binds exactly the inputs of the selector and of the versions, runs the selector, then only the selected version, and answers `{version, allowed, release, facts}`, with the bound facts in the order of the selector's inputs, then the inputs of the enumeration's first label that the selector lacks (P9). A run's answer is compared as canonical text with that order. A fault of the facts, and a guard or a result that fails in the selector or the selected version, is `invalid` at `evaluate`. A version that is not selected does not run, so its failure refuses nothing. |
| V7 Candidates | `fingerprints` of a rule document and its schema documents answers the fingerprint of each rule that returns a `boolean` that is not nullable, and no other rule, whether or not it is pinned. A rule without `returns` is no candidate. It reads every schema document as a load does, and refuses the whole document when one rule does not compile (P6, P11). Its documents are `rules` and `schema:<name>` alone; a builder of a call refuses any other, and no line holds one. |

The release is the SHA-256 of the canonical JSON of `{"rules": <rule document>, "pins": <verified pins>, "schemas": <schema documents by name>}`. The source fingerprint is that of the rule document alone. An answer of a load is `{"pins", "release", "source"}`; an answer of `fingerprints` is the mapping from a name to its fingerprint. Both are compared as JSON objects, so their members' order does not count.

### 3.1 Places that docs/rules.md leaves open

docs/rules.md is silent, or leaves room, at the places below. Java's behaviour stands at each, except P6 and P12, where Java contradicts itself. A person decides them before the freeze, and docs/rules.md then states each. A line of section 4 tests each.

- **P1.** The canonical JSON, the release `{"rules", "pins", "schemas"}`, with `schemas` empty when there is none, and the source fingerprint, as section 3 states them.
- **P2.** A fingerprint hashes scalar text, not meaning.
- **P3.** A reference is an input or a `returns` whose text holds `#`; only a reference adds `contracts`.
- **P4.** The contract form of `VersionedRules.contract`. An array is streamable only when its schema holds `type` and `items` alone, so a `description` added to an array changes the contract, and a changed one does not. `minimum` and `maximum` keep their text, so `48`, `48.0`, `+48` and `4.8E1` are four contracts; `minLength` and `maxLength` are read as integers, so `+05` and `5` are one. `required` is sorted by UTF-16 code units; `choices` keeps its order; the order of `properties` does not count.
- **P5.** A load reads every schema document in the YAML subset, referenced or not. The check `openapi: 3.1` applies only to a schema that a reference reads, so an unreferenced document of the subset that is no OpenAPI loads, and its data enters the release.
- **P6.** `fingerprints` reads every schema document as a load does. Java read them lazily, so it accepted a schema that a load refuses; it now reads them as a load.
- **P7.** A load judges no selector; `selector` judges one when a run asks for it.
- **P8.** The inputs of the versions are compared as types are compared for a composition (COMPOSITIONS.md P9), their order aside.
- **P9.** The facts of a run follow the selector's inputs, then the inputs of the enumeration's first label.
- **P10.** Predecessor pins are compared as exact text, so a predecessor's pin in capitals is refused.
- **P11.** `fingerprints` refuses the whole document when one rule does not compile, and leaves out a rule without `returns`.
- **P12.** Two versions, or a version and its selector, whose names differ in case alone are refused at `compile` by every path. Java's generated path could not hold them, while its interpreter ran them; this follows COMPOSITIONS.md P10.
- **Q1 to Q5,** as Java does them: a pin named twice is refused; a pinned rule that no selector offers is accepted; a predecessor's pin of a rule that the successor lacks, or holds unpinned, is refused; a selector of one label is accepted; a selector cannot offer another selector, which cannot be pinned.

## 4. The cases

`generator/versions.py` writes `versions.jsonl` and `version-contracts.jsonl` beside this file, from `version_documents.py`, `version_draws.py`, `version_cases.py`, `version_refusals.py` and `version_contracts.py`. It draws from the seed 20261226, uses the standard library of Python only and shares no code with either build. It refuses to write a file with fewer lines per law than below.

Each line holds `id`, `law`, `label`, the `call`, the `documents` as a mapping from a name to its text, and either `expected`, a value, or `invalid`, a stage. A line of `load` may hold `predecessorPins`. A line of `run` holds `selector` and `facts`. A line of V1, V2 and V3 holds a `group`: the lines of one group are variants of one library.
A line of `fingerprints` passes `rules` and each `schema:<name>`, and no other document. Java's test hands them to `VersionedRules.fingerprints` of documents, which refuses any other name and whose form of paths reads the same documents. Node's `fingerprintsOf` takes the rule document and the schemas apart, so its test refuses any other name before the call.

- **The oracle of `versions.jsonl`.** The generator draws each library as data: rules of comparisons and sums over integer facts, such as `months > 0 and pause >= 0`, selectors of the form `'A' if day < 100 else 'B'`, and their inputs. It writes each document as YAML text. It computes every fingerprint, the release and the source fingerprint from that data, by its own canonical JSON and `hashlib.sha256`. For a run it computes the selected label and the selected version's value from the drawn trees with Python's integers. It reads no text it wrote. It checks its canonical JSON against the three pins of `example/versioned-renewal/pins.json` before it writes a line.
- **The oracle of `version-contracts.jsonl`.** The generator writes this file without answers, so Java's writer must run after each run of the generator. The generator cannot resolve a schema, so it writes V3's questions and the relations it knows: whether each candidate's fingerprint, and the release, stays the same as on the first line of its group or differs. Java's `WriteVersionAnswers` answers each line with the interpreter and refuses to write the file when an answer breaks a stated relation, when a load or a `fingerprints` line of V3 or of the example gives no value, or when the example's candidates are not its `pins.json`. A relation compares two values only. The freeze pins Java's file. Where docs/rules.md decides a relation, the generator states it: a nullable type with `null` first, `additionalProperties: true`, `format` added and a `$ref` to an equal schema keep the contract. Java's answer judges Node on every line. The example's lines are answered the same way.
- **Presentations (V1).** Members of a rule and the rules in drawn orders, while each rule's `inputs` keep theirs; block and flow mappings; plain, single-quoted and double-quoted scalars; anchors on a mapping that the document holds twice, with aliases, at most 50 to collections; comments; blank lines; indentation of two and of four. Each group holds four presentations. A scalar is quoted when its plain form could read as another text. Flow collections and quoted scalars stay on one line, and no raw tab is written.
- **Texts (V1, V2, V6).** One library in four holds a text literal of this alphabet: `é`, `ü`, U+FFFD, a character beyond U+FFFF, `\x7f` and `\uffff` as escapes of the rule language, an escaped `"` and `\`, and a lone surrogate U+D800 written as an escape of YAML's double quotes. Raw U+007F and U+FFFF are refused in a document, so they reach a scalar only as escapes. An astral character is one code point in the generator. One library in four holds an unreferenced schema whose property names are `a`, `1`, `__proto__`, `constructor`, `é`, U+E000, U+FFFD, a character beyond U+FFFF and U+D800, so the order by code points differs from the order by UTF-16 code units in the release. One draw of labels in five is `__proto__`, `constructor` and `valueOf`.
- **Changes (V2).** Five forms of one meaning, such as `day > 0` and `day > 0.0`, each give their own fingerprint (P2). A closed list that keeps a valid rule valid: a constant changed by one; an operator changed, such as `<=` to `<`; an input renamed with every use; a space added inside the result; an empty `derive` added; the guard removed. The generator refuses a change that leaves the rule's data unchanged. One group in five changes the order of the selector's labels instead, which is no pinned rule. Each variant is fingerprinted, loaded with the pins before the change, and loaded with its own.
- **Contracts (V3).** The rule `Fit` reads `shop#/components/schemas/Terms`, `Flagged` returns `shop#/components/schemas/Flag`, `Maybe` returns a nullable Boolean and is no candidate, and `Plain` holds no reference. Each group holds the schemas as drawn; the components in another order with a comment; a description changed on an object and on an array; a description added to an array; the maximum written with a point, a sign and an exponent; `minLength` written as `+05`; `required`, with U+FFFD and an astral name, reordered; an enumeration reordered; `properties` reordered; a nullable type with `null` first; `additionalProperties: true` written; `format` added; a `$ref` to an equal schema; a schema no reference reaches changed; a maximum changed; a required name dropped; a property of another type; and the description of `Flag` changed. Each is fingerprinted and loaded with the pin of `Plain`.
- **Continuity (V4).** A successor equal to its predecessor; one with a new pin; one that drops a pin; one whose rule changed under the same name; predecessor pins that name a rule the successor lacks or holds unpinned (Q3); no predecessor pins; a predecessor's pin in capitals (P10); and one of the selector.
- **Pins and selection (V5, V6).** Each refusal changes one place of an accepted base, which is a line of its own, so a port without that one check would accept the refusal. A pin not of the form is the true fingerprint in capitals or one digit short or long; a pin of another rule is a well-formed fingerprint; a pinned rule of a number is pinned with the hash of its mapping. The selector's refusals: an unknown selector; one of an integer, of an open text or of a Boolean; a label that is a rule but not pinned; a label that is no rule; a version with one input more; a version that reads an input as another type; a selector that reads a version's input as another type; versions that read one enumeration in two label orders; a selector that reads it in another order than the versions; two versions whose names differ in case alone, and a version named as the selector but for case (P12); a selector that offers another selector (Q5). Controls: versions with the same inputs in another order, which runs (P8), and a selector of one label (Q4).
- **Runs (V6).** Every library of a run offers two labels or more. One selector in three reads an input of the versions. The facts of each line stand in a drawn order, while `expected` holds them in the order of P9, so a port that answers the facts in their given order differs. Each version holds its inputs in an order of its own. Facts are integers from -5 to 250, so each threshold of a selector is met from both sides. One run in eight leaves a fact out, adds one or gives a text; one in eight fails a guard of the selector or of the selected version; one in eight fails a guard of a version that is not selected and must still answer. A share is met when the library can give it in 400 draws.
- **Candidates (V7).** Libraries with rules of a number, of an enumeration and without `returns`; a rule that does not compile; a reference to a schema that is not given; an unreferenced schema of valid YAML that leaves the subset by a quoted scalar over two lines, which is refused (P6), and one of the subset that is no OpenAPI, which is accepted (P5); a document of 50 aliases to a collection, accepted, and of 51, refused.
- **The example (H3).** `fingerprints` and `load` of `example/versioned-renewal` with its `pins.json` and `openapi.yaml` under the name `openapi`. Its selector `newAgreement` runs on a grid of 168 facts, days on each side of 100 and 200, months on each side of 48 and 60 and pauses on each side of 0; `existingAgreement` runs on 180 points drawn from the same grid. Their facts stand in a drawn order too.

| Law | Least lines |
|---|---:|
| V1 | 400 |
| V2 | 300 |
| V3 | 80 |
| V4 | 100 |
| V5 | 40 |
| V6 | 600 |
| V7 | 60 |

## 5. Measure and decision

- **Measure.** For each build and each Java path, the count of lines whose answer differs from the expected answer, by law and by stage.
- **What counts as invalid.** Only a refusal of the language is `invalid`: an `IllegalArgumentException` in Java, an `InvalidRule` in Node. An uncaught error, a stack overflow, and an answer that takes longer than 2 seconds, the bound of LAWS.md 3.3, are differences. The bound covers the load and the run of the interpreter and of Node, not the generation and compilation of a class. A refusal of the generator alone is the generated path's answer, and so a difference.
- **Shares.** The run reports per law the share of `invalid` lines and their stages, and for runs how often each label is selected.
- **Pass.** Zero differences in Node and in Java's interpreter on `versions.jsonl`, in Node on `version-contracts.jsonl`, and for runs of both files in the class that `VersionSource` generates, named `Selection` in a package of its line.
- **Every line runs.** A difference does not stop the run; all differences are reported.
- **A Java difference** blocks the merge of Node's versions. docs/rules.md decides whether Java or the oracle is wrong. Where it is silent, a person decides by an amendment that changes docs/rules.md.
- **A Node difference** is a fault of Node and is fixed before its pull request merges.
- **No case is removed** to make a run pass. A case may only be corrected by an amendment that names it and the reason.

## 6. What this does not claim

- Each line compares the stage of a refusal, not its reason.
- A pin detects a change only against a pin kept outside the release; it is no signature. Authenticity rests on pins retained elsewhere and on access control, as docs/rules.md states.
- The drawn rules use integers, comparisons, sums and texts. Folds, templates, records and lists reach a fingerprint only through the example and the rules of V3. Whether a selector's thresholds are right for its domain is not judged, only that both builds apply them alike.
- V3 and the example judge Java by the stated relations only. Where the generator states none, both Java and Node may share a fault that no line sees.
- The archive of decisions and its replay are not part of this file.
- A collision of SHA-256 is not tested.
- A single rule of 2,500 inputs, which javac refuses while the interpreter answers, is a bound of rules, left open by COMPOSITIONS.md Amendment 3. No line here reaches it, and it stays open.
- The 2-second bound does not judge how long javac takes for a generated class.

## Amendments

### Amendment 1: the freeze (2026-12-24)

- **Why.** The re-check of version 3 judged it ready to freeze, once the person decided P1 to P12 ([review-versions-1.md](review-versions-1.md)). stibe decided them on 2026-12-24 by a decision card: as Java does them, with the two alignments P6 and P12. docs/rules.md states each.
- **The files.** Generated with Python 3.13.18. Java's interpreter at commit `397b31d`, whose `VersionedRules` holds P6 and P12, answered `version-contracts.jsonl`.
  - `versions.jsonl` `60c4dfa3df67b7cc4a586198daa911f2c5a2d562789db28040f49e5b31d666cf`: 1,657 lines, 1,252 values, 227 invalid at `compile`, 178 invalid at `evaluate`.
  - `version-contracts.jsonl` `f357885c7b4a286f117cc6475e89e2b7d7e702f7d08ebd0e81c5102852086d15`: 602 lines.
- **The generator.**
  - `versions.py` `85773781ad10c3ab191f52837d449bcfa92d05eb213364aa2052b3c559cb8af9`
  - `version_documents.py` `6adf2f3fef8cc51e77ac30def9e142d3f256a9d61a03f68e9ab9d5d7b9b9bd8a`
  - `version_draws.py` `132fc03c89c2926e2033f1f97edcc791125f7113dd70e9db932578170d6ba25e`
  - `version_cases.py` `734e8f0d7c6256287b02d78b5b34bad24133cac6ef6da34fb6cc4d8e218ffb6b`
  - `version_refusals.py` `84ac7aa2e4d2fedeb576fa79080c8e8b09d53ae47f8da7c2ec7ce211742bc098`
  - `version_contracts.py` `6797b7b5342c3814afbd4bc2f1178cb83d7d97935eec7dab9e909d813ab6cd36`
  - `WriteVersionAnswers.java` `f9289a2b0fdaa3e4e9b1e1810425d407053a42cb9eccb6e438877577d08db8f1`
- **A deviation.** The push of commit `9a90adf` started CI on the pull request before this freeze. Its job `node` ran `versions.test.ts` on these two files and ended green before the run was cancelled; its job `test` was cancelled before Java's `VersionCasesTest` ran. So Node's result on these files was known before the freeze, which section 1 meant to exclude. The files are byte for byte those that the re-check judged, and no line has changed since, so no case was chosen after the result. The person had not yet decided P1 to P12 then; the decision kept the files as they were.

### Amendment 2: the run (2026-12-24)

- **Node.** `node --test rules/test/versions.test.ts` read the frozen files of Amendment 1: 1,657 lines and 602 contract lines, no difference from the oracle. The test times each line, so each load and run kept the bound of section 5.
- **Java.** `VersionCasesTest` ran the same files through the interpreter and through each library's generated class: no difference and no crash. Java's test does not time each line; the whole test took 7.9 s, so the bound of section 5 was measured in Node alone. That is a deviation from section 5, recorded here.
- **Verdict.** H1, H1b, H2 and H3 hold on these cases. The stop criterion of section 5 did not trigger in Node. No finding needed a change of code after the freeze.
- **What this does not claim.** It covers only the drawn cases and the two languages. It does not claim that two versions which differ only in presentation can never give two releases, beyond the closed list of law V2.

### Amendment 3: finding F6 of the code review (2026-12-24)

- **The finding.** An independent code review after the run found that Node's `fingerprintsOf` took the schemas by bare names. It so accepted an empty schema name, which Java's `fingerprints` refuses. The refusal of a document of no known name stood only in Node's test harness. No frozen line called `fingerprints` with such a document, so the run could not see it.
- **The fix.** Node's `fingerprintsOf` now takes the documents as Java's does and checks them in one pass, in document order, as Java reads them. Java's two copies of that pass became one helper.
- **The cases.** Following the person's rule that a settled edge case becomes a shared case, `version-findings.jsonl` holds five lines of law V5, written by `generator/version_findings.py` after the freeze. It leaves `versions.jsonl` unchanged.
  - `version-findings.jsonl` `16e9c74990badb61f2f921b98334490a6de6b9cc150d6bc12a110ff365c5d918`
  - `generator/version_findings.py` `064bf2e889d9a4eaea95425947f7a0851490b3dea18c25bda0491cb33465307d`
- **The run.** Java's interpreter and Node answer all five lines as written. Java refused the four documents before the fix too.
- **What it replaces and what it does not test.** Section 4's sentence that Node's test "takes the rule document and the schemas apart" no longer holds: the library takes the documents itself. The order of reading changed in Node's `loadVersioned` too: each schema is read where its name is checked, as Java reads it, where all names were checked first. Every refusal of these lines is `invalid` at `compile`, so a line compares the stage alone and cannot show that order; line `f6-3` holds it as a case, not as a test of it.
- **Not fixed here.** The review found that a schema of nested aliases expands exponentially in Java and Node alike, within the bound of 50 aliases: 20 levels take about half a second in Node, 25 did not end within 100 seconds. The two languages do not differ on it, and it predates these laws. It stays open as a bound of the YAML reader, beside the three bounds of BOUNDS.md.
