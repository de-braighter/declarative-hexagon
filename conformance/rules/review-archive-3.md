# Blind re-check of the archive laws, version 3

Date: 2026-12-24. An independent reviewer re-checked ARCHIVE.md version 3 against the Must items of [review-archive-2.md](review-archive-2.md). The reviewer is a model session that wrote neither the plan, nor the generator, nor the port.

## What was read

- `conformance/rules/ARCHIVE.md` (version 3) and `review-archive-2.md`; `docs/rules.md`, "Edge cases of the archive".
- Java: `DecisionArchive.java`, `VersionedReplay.java`, `ExactValues.java`, and `Kernel.Rational`.
- The harness: `WriteArchiveAnswers.java`, `ArchiveLines.java`, `ArchiveCasesTest.java`.
- The generator: `archive*.py` and `exact_text.py`, with the diff of commit `2f408b5`.
- `archive.jsonl` (1,341 lines), counted and decoded by a script of the reviewer.

The reviewer read no Node source, ran no Node, and ran neither the writer nor the generator. It changed no file but this one.

## The required changes of review 2

| Item | Verdict | Why |
|---|---|---|
| R1 key order of the writer | Resolved | Five `records` lines hold U+FFFD, U+FFFF, U+1F600 and `z` in every mapping, documents included. The reviewer decoded a release file: its members stand in UTF-16 order (`z`, D83D, FFFD, FFFF), not by code points. One identity, one repeat and their round trips follow. Review 2 asked for 10 lines; 5 suffice, since every one of them fails a writer that sorts by code points. |
| R2 edges of the bounds | Not fully resolved | The read side is right. `ExactValues.readValue` refuses a list or record at `enclosing` 1,000, the entry at 0. "A list inside 999 others" reads, and "a list" and "a record inside 1,000 others" refuse. "A numerator of 10,000 digits" (10^10000 − 1) reads, and 10,001 digits refuse. The record side is unchanged: the refused records still nest to 1,002 and 1,001, and no record line holds a value at 999 or a number of 10,000 digits. A Node record that refuses at 100 levels passes every line (N1). No denominator of 10,000 digits is drawn (N4). |
| R3 store paths only when allowed | Resolved | Six `java` lines, "not allowed, a store path that does not read", answer `allowed` false and an empty `projected`. This matches `VersionedReplay`:54-56. |
| R4 what a record leaves | Resolved | Every refused record and every conflict answers `left`, written by `leftOf` in WA. The 15 refused records leave nothing. In each of the 20 conflicts, the reviewer recomputed the hash of every file that stood before: it is unchanged. Each decision conflict leaves the written release file, and no `*.tmp` remains. A successful record answers no `left` (N5). |
| R5 refusals of C1 by kind | Resolved, option (a) | C1 now names what the typed surfaces carry, and each kind it names has one `record` line and one `identify` line. §7 does not yet name the kinds that A1 still claims and no line reaches (N6). |
| R6 two refusals of A6 | Resolved | There are 8 lines of "a fact beyond the inputs", now stated in A6. There are 10 lines of "a run that refuses", from guard runs of `versions.jsonl`. A stage alone cannot tell such a refusal from a result that differs (N7). |
| R7 a result that is no record | Resolved | A6 states it after the comparison, as `VR`:48-51 orders it, and says that no line reaches it. |
| R8 the choices decided | Not resolved | docs/rules.md now states C1-C8, but says "provisional until confirmed". §4.1 records no decision of the person with its date. Its first sentence, "docs/rules.md does not state these", is now false (N2). |
| R9 provenance of version 2 | Resolved for version 2 | §7 records the author, the times, that the author wrote the Node port, the typed signatures, and the change of `DecisionArchive`. Line 5 is corrected. Version 3 is not recorded (N3). |

## New findings

**N1 (Must). The record side of R2 still has no edge. `archive_refusals.py:5-17`, `:37-39`.**
`nested(DEEP)` and `nested_records(DEEP)` put the innermost value inside 1,002 others, and the result inside 1,001. The read side was moved to the edge; the record side was not.
*Fix:* Add `record` lines, each also as `identify`: facts `{"f": …}` whose innermost list lies inside exactly 999 others, which record. Add the same at exactly 1,000, which refuse with an empty `left`. Add one record of a numerator 10^10000 − 1, written as `{"$number": …}`, which records. `ArchiveLines.rationalOf` already carries it.

**N2 (Must). §4.1 contradicts docs/rules.md, and the choices are still provisional. ARCHIVE.md:54; docs/rules.md:463.**
*Fix:* Record the person's final decision on C1-C8, with its date, in §4.1. Replace "docs/rules.md does not state these" with "docs/rules.md, Edge cases of the archive, states each". Remove "provisional" from docs/rules.md once the decision stands.

**N3 (Must). Version 3 has no provenance. ARCHIVE.md §7.**
Version 3 changed the generator, the answer `left` of WA, and the stack and count of `ArchiveCasesTest`. The Node tests changed too, as the commit's file list shows. §7 records none of this.
*Fix:* Add a bullet for version 3: its author, its time, and what changed in the generator and the Java harness. Say that `DecisionArchive` did not change. Record the hashes and versions at the freeze, as §7 says.

**N4 (Should). No denominator at its edge.** Only the numerator of 10,000 digits has a control.
*Fix:* Add a control `1/(10^10000 − 1)` in `rehashed`.

**N5 (Should). A successful record answers no `left`.** A Node that leaves a `*.tmp` file after a successful record, or a repeat that rewrites a file, passes.
*Fix:* Answer `left` on every `record` line, or at least on `repeats`.

**N6 (Should). A1 claims refusals that §7 does not exempt.** A1 refuses at `record` whatever a read refuses. No line draws facts, inputs, store or documents that are no mapping, or an `allow`, release or selector of another kind. Java's harness cannot carry them.
*Fix:* Name these kinds in §7, as R5(a) asked.

**N7 (Should). "A run that refuses" cannot fail on its own.** The archived result is another run's, so a Node that ignored the guard would still refuse at `replay`, because the result differs.
*Fix:* Say so in §7, or set the archived result to what the selected version gives without its guard.

## Should items of review 2 left open

- R10, R11, R15 and R17 are resolved.
- R12 is in part: 6 refusals of a release file, not each canonical one.
- R16 is in part: §2 now names the members of the answers, but no rule keeps a JSON number with a fraction out of a line. Today there is none; the reviewer counted 0.
- R13, R14 and R18 are open.

None of these blocks a freeze. R14 now matters more, because a refused record's answer holds `left`, and an `IllegalStateException` of the harness would be answered as a refusal. It should be narrowed before the freeze.

## Verdict

**Revise.** R1, R3-R7 and R9 for version 2 are resolved, and the read side of R2 is right at both edges. Three Must items remain, each small: the record side of the bounds (N1, the rest of R2), the person's decision on the choices (N2, R8), and the provenance of version 3 (N3).

**Counts:** 3 must (N1-N3), 4 should (N4-N7), plus the open Should items of review 2.
