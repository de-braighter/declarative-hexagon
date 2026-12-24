# Blind re-check of the archive laws, version 2

Date: 2026-12-24. An independent reviewer re-checked ARCHIVE.md version 2 before the freeze. The reviewer is a model session that wrote neither the plan, nor the generator, nor the port.

## What was read

- `conformance/rules/ARCHIVE.md` (version 2, with the change to §2 made during this review: the bound of 10,000 digits) and `review-archive-1.md`.
- Java: `DecisionArchive.java` (after the change for C1 and C2, commit `03f63e4`), `VersionedReplay.java`, `ExactValues.java`, and the parts of `Kernel.java` (`Rational`, `value`, `bool`, `field`) and `RuleOutput.java` (`select`, `segments`) that these call.
- The harness: `WriteArchiveAnswers.java`, `ArchiveLines.java`, and the timing of `ArchiveCasesTest.java`.
- The generator: `archive.py`, `archive_evidence.py`, `archive_refusals.py`, `archive_names.py`, `archive_files.py`, `archive_rehashed.py`, `archive_replays.py`, `exact_text.py`.
- `archive.jsonl` (1,267 lines), counted and sampled by a script of the reviewer. `docs/rules.md`:429-458.

The reviewer read no Node source under `node/rules/src/`, ran no Node, and ran neither the writer nor the generator. It changed no file but this one.

Short names: `DA` is `DecisionArchive.java`, `VR` is `VersionedReplay.java`, `EV` is `ExactValues.java`, `AL` is `ArchiveLines.java`, `WA` is `WriteArchiveAnswers.java`.

## The required changes of review 1

| Item | Taken in | Note |
|---|---|---|
| M1 format of ExactValues | Yes | §2 matches `EV:20-31`, `:53-81`, `:126-129`. `exact_text.py` is independent and right: it sorts names by their UTF-16 big-endian bytes, which is `String.compareTo`. But the trap of key order is not drawn where it counts (R1). |
| M2 canonical read | Yes, with gaps | The list is complete and true of `EV:33-44`, `:87-123` and `Kernel.Rational`. The bounds have no control at their edge (R2). Two lines are weaker than their label (R10, R11). The release file gets one canonical refusal only (R12). |
| M3 refusals by exception | Yes | §5:71-75 is true of Java. The harness catches more than §5 names (R14). |
| M4 rationals in answers | In part | `{"$number": "n/d"}` and A3's reading are stated. How a line hands a number to Java is not (R16). |
| M5 unreadable records | Replaced by C1 | Java now refuses before it writes (`DA:37-40`). No line observes that nothing was written (R4). C1 claims refusals that no line can reach (R5). |
| M6 files before, `identify` | In part | `files` before the call and `identify` are in. The files after the call are not answered (R4). |
| M7 replay | In part | Null `allow`, `$`, invalid form, trust absent and empty, load, selector and bind are drawn. Missing: allowed false with a store path that does not read; a run that refuses after binding; a fact beyond the inputs (R3, R6). A6 misses one refusal of Java (R7). |
| M8 bytes and folders | Yes | `files` holds Base64 and folders; three kinds of changed byte; listings of a file, empty, missing, a folder named as an id. |
| M9 provenance | In part | Version 1 is recorded. Version 2's generator and the Java change are not (R9). |
| M10 choices | In part | C1-C8 are listed. docs/rules.md states none of them (R8). |

## Laws against Java's code

- **§2, exact text.** True of `EV`. The bound "more than 10,000 digits" matches `Kernel.java:49`: `abs()` of the numerator and the denominator must be below 10^10000. "A list or record inside 1,000 others" matches `EV:356` with the entry's own record counted.
- **A1.** True. `record` and `identify` encode both texts, then decode them and run `evidenceOf` (`DA:37-40`, `:53-56`, `:60-63`), before `save`. Each save writes a temporary file `decision-*.tmp`, forces it and moves it (`DA:184-191`). One wording is too broad (R15).
- **A2.** True of `DA:180-183` and `:192-193`.
- **A3.** True. `Kernel.value` turns every number into a rational, and `entry.get` gives null for an absent member.
- **A4.** True, in Java's order: `readVerified` (`DA:170-175`), `decode`, `object`, `format`, `documents`, the release file, then `evidenceOf` (`DA:108-113`), where `strings(sourceValues)` comes first. C2 is in `DA:116-120`. The order is not observable (R13).
- **A5.** True of `DA:88-95`.
- **A6.** True as far as it goes (`VR:241-266`): read, then trust, load, release, selector and run, exact result, `allow`, store only when allowed. It omits one refusal (R7).

## Must (blocks the freeze)

**R1. No record draws the trap of key order. ARCHIVE.md:81; archive.py:66-68, :92-98.**
The table claims "U+FFFD beside an astral name" for `records`. No line of `archive.jsonl` holds U+FFFD. In no record do two names fall in a different order by code points than by UTF-16 units. The keys of `KINDS` are `a`, `b`, `e`, `z`, `é` and the empty name, and the inputs `{"😀": "x"}` have one name only.
So a Node encoder that sorts by code points writes the same bytes on every `records` line and passes H1. Only `rehashed` ("members in code point order") tests the reader, never the writer.
*Fix:* Draw names `"\ufffd"` and `"\U0001f600"` together in facts, inputs, store and documents. Do this in at least 10 `records` lines, and in their round trips and identities.

**R2. The two bounds of the canonical read have no control at their edge. §2:24; archive_rehashed.py:197-199; archive_refusals.py:100-102.**
The refused nesting lies past the bound, not at it:
- "a list inside 1,000 others" puts its innermost list inside 1,002 others: the entry, `facts`, and 1,000 lists.
- The refused records go to 1,002 and 1,001.

No line reads a value at the deepest allowed nesting, a list inside 999 others. No line reads a number of 10,000 digits.
A Node with a bound of 100 levels, or of 1,000 digits, passes every line, and so does one off by one.
*Fix:* Add a pair of lines at each edge, for read (`rehashed`, with `expected`) and for record. For nesting: a list inside exactly 999 others reads, and one inside exactly 1,000 refuses. For digits: a numerator 10^10000 − 1 and a denominator of 10,000 digits read, and 10^10000 refuses. Write the digits as text, since Python refuses `str()` of an int past 4,300 digits by default.

**R3. "Only when allowed, each store path is read" has no line. A6, ARCHIVE.md:48; archive_replays.py:264-282.**
Every replay that answers allowed false holds only store paths that read. The script found 30 such lines; all their paths read. The changed replays with a bad store path all set `allow` to null.
A Node that reads every store path before it judges `allow` passes all lines. This was M7's first control.
*Fix:* Add at least 5 replays of a base whose result has `allowed` false, with `allow` `allowed` and a store path `missing` or `a..b`. Each answers a value, `allowed` false and an empty `projected`.

**R4. No line observes what a record writes or leaves. A1 and A2, ARCHIVE.md:43-44; §5:67; WA:85-89.**
A refused record answers only `invalid`. A conflict answers only `invalid`. So these parts of A1 and A2 are judged by nothing:
- "writing nothing", the point of C1;
- the order "a release file before the decision is written, a decision file after the release file was written";
- "leaving it as it is".

A Node that writes the release file and then refuses, as Java did before C1, passes. So does one that overwrites a changed file. M6 asked for "answer the files after it".
*Fix:* Give each `record` line an answer `after`: the archive's files after the call, as a mapping in the form of `files`. The generator states it for `refused records` (no file), `conflicts` and `repeats`. For a release conflict: only the changed file. For a decision conflict: the changed decision file and the written release file. No `*.tmp` file may remain.

**R5. C1 claims refusals that no line reaches. ARCHIVE.md:54, table :83; archive_refusals.py:85-103; AL:213-221.**
C1 says a record refuses an `allow` that is neither a text nor null, a release or selector that is no text, and facts that are no record. The lines draw only nulls, and wrong kinds inside a mapping. The comment in `archive_refusals.py` says why: only what "both typed surfaces can carry".
Java's harness cannot carry the rest:
- `textOrNull` turns an `allow` of `5` into null, so Java would record it as allowed;
- `mappingOf` on facts that are a list throws a `ClassCastException`, which stops the writer.

Node's record is never judged on these kinds. The table's "each refusal of C1" is not true of its lines.
*Fix:* Choose one of two.
- (a) State in A1 the types of a record's members: texts or null, mappings or null, mappings of texts. Say that the lines draw only these, and move the other kinds to §7.
- (b) Let the harness refuse a member of the wrong kind at `record`, and add at least 2 lines for each kind that C1 names.

**R6. Two refusals of A6 have fewer than the 5 lines that §5 promises. Table, ARCHIVE.md:91; archive_replays.py:269.**
- "the run refuses" after the facts bind has no line. The one change, `facts: {}`, fails at binding.
- M7 asked for facts with a member beyond the inputs. A6 does not say whether that refuses, and no line shows it.

*Fix:* Add at least 5 replays whose facts bind and whose run refuses. Take such facts from a `versions.jsonl` run that Java refuses. Add at least 5 with an extra fact, with Java as their oracle, and state the answer in A6.

**R7. A6 omits a refusal of Java: a result that is no record. ARCHIVE.md:48; VR:259; DA:81-84, :154-156.**
`withEvidence` calls `object(result)`, so a replay whose result is a list, a text or a number refuses with `IllegalArgumentException`. It refuses even when `allow` is null.
A6 says "otherwise `allowed` is true when `allow` is null". A port that follows A6 would answer a value. No line reaches this case: the kind lines with such results never load their documents.
*Fix:* State it in A6, after the comparison of the result. Add lines when `versions.jsonl` holds a run whose result is no record. Otherwise name the gap in §7.

**R8. The choices are not yet the definition. ARCHIVE.md:52; docs/rules.md:429-446.**
§4.1 says a person decides C1-C8 and docs/rules.md then states each. The person's choice is provisional, and docs/rules.md states none of the eight: not the format, not that a record refuses unreadable evidence, not a null `allow`, not a stored null, not an empty trusted set, not that the listing reads no file. M10 asked to freeze only after both.
*Fix:* Before the freeze, record the person's final decision with its date in §4.1. Then either update docs/rules.md, "Archive", or state that the port's pull request updates it and that the freeze waits for it.

**R9. The provenance of version 2 is not recorded. ARCHIVE.md:5, :109.**
Line 5 says the generator is written from this file alone. Line 109 says the first generator was written "from Java's sources and this file", by the author of the Node port.
For version 2, §7 records nothing:
- the author and the time of the rewritten generator;
- whether its author had read `archive.ts` or `archive-files.ts`;
- that its choice of refused records follows the builds' signatures (`archive_refusals.py:85`);
- the change of `DecisionArchive` made for C1 and C2.

M9 also asked for the sha256 of the generator files and of `archive.jsonl`, the Python and JDK versions, and Java's commit. "The freeze records them" may stand for the hashes, but not for the facts above.
*Fix:* State these in §7 now. Correct line 5 where it is not true. Record the hashes and versions at the freeze.

## Should

**R10. "Base64 without its padding" is not always that. archive_rehashed.py:179.** When the text has no padding, the line cuts its last sign, so it tests a cut text. *Fix:* Draw it only from texts that end in `=`, or name the second case "a cut text".

**R11. "Base64 of the URL alphabet" also holds two trailing bytes. archive_rehashed.py:180.** A decoder that takes `-` and `_`, as Node's `Buffer` does, refuses the line for its trailing bytes. So the line cannot show that the URL alphabet is refused. *Fix:* Change only `+` and `/` of a text that holds them to `-` and `_`, and append nothing.

**R12. The release file gets one canonical refusal. archive_rehashed.py:234-241.** Review 1, M2 said the list applies to the release file too. Only a version byte of 2 is drawn there. *Fix:* Draw each refusal of `canonical_refusals` once on a release file as well.

**R13. The order of A4 fixes no answer. ARCHIVE.md:46.** Every check of A4 refuses at `read`, so no line can tell the order. *Fix:* Say in A4 that the order is Java's and fixes no answer, or that a later stage may name the check.

**R14. The harness counts more throws as refusals than §5 names. WA:87, :137; ARCHIVE.md:72, :75.** `record` catches every `IllegalStateException`, not only one that wraps an `IOException`. `replay` catches every `IllegalStateException`, and also `IOException`, after a read that passed. An `IllegalStateException` thrown while the documents load would be counted as a refusal without a stop. *Fix:* Narrow the catches to §5, or widen §5 and say why.

**R15. `identify` "refuses where a record refuses" is too broad. ARCHIVE.md:43.** `identify` reads no file, so it does not refuse a conflict of A2. *Fix:* "refuses the evidence that a record refuses (C1)".

**R16. The form of a line and of an answer is not fully stated. §2:28-29, §5:67-68; AL:186-205.**
- The members of a read answer (`release`, `documents`, `selector`, `facts`, `result`, `inputs`, `allow`, `store`) are not named. Nor are those of a replay answer (`release`, `result`, `allowed`, `projected`), nor `expected` of `identify` and `list`.
- The evidence of a line writes a rational as `{"$number": …}` beside plain JSON integers. A record whose one member is a text `$number` therefore cannot stand as evidence.
- Java's harness reads a JSON number with a fraction or an exponent as a `double` (Jackson's default, `AL:190`). Today no line holds one, but nothing keeps it so. This was M4's last point.

*Fix:* State the members and the two forms in §5. Require that a line holds no JSON number with a fraction or an exponent, and let `archive_files.py` check it.

**R17. A changed replay may stand on a base that never loads. archive_replays.py:299-302.** `replayable` keeps the 30 kind records, whose documents (`x: 1`) do not load. A refusal line on such a base passes for the wrong reason. This seed drew none: all 8 controls answer a value. Another seed may draw one. *Fix:* Exclude bases whose plain replay Java refuses. Or check, in the second pass, that each sampled base's control answers a value.

**R18. Small gaps of listings and records.** No listing draws `releases/` present with `decisions/` missing (review 1, S2). No record draws `decisions` standing as a regular file, which `Files.createDirectories` refuses (`DA:178`). *Fix:* Add one or two lines of each.

## Counts against the table

Each group meets its least count: records 170, identities 30, refused records 30, repeats 30, conflicts 20, round trips 170, changed bytes 150, changed names 44, rehashed 185 (5 bases, each with 20 canonical refusals, 11 member refusals, 3 release refusals and 3 controls), listings 30, replays 408.
Trusted sets: absent 170, empty 54, without the release 45, with it 42. The counts are met. R1, R2, R3, R5 and R6 are where a group's lines are weaker than the table claims.

## Can the measure judge a Node run?

Mostly yes. §6 compares texts exactly, values as canonical JSON, and refusals by stage. Java's test times each line against 2 seconds (`ArchiveCasesTest.java:21`).
It cannot judge what no answer holds: the files after a record (R4), and the members of the answers, which are not named (R16).

## Verdict

**Revise.** The laws are true of Java's code as it stands, and §2 now matches ExactValues and `Kernel.Rational`. The generator's encoder is independent and right.
But the lines do not test several things the laws claim:
- the key order of the writer (R1);
- the edges of both bounds (R2);
- that store paths are read only when allowed (R3);
- what a record leaves on disk (R4);
- C1's refusals of other kinds (R5);
- two refusals of A6 (R6).

A6 omits a refusal that Java makes (R7). The choices are not yet decided and stated in docs/rules.md (R8). The provenance of version 2 is not recorded (R9).

**Counts:** 9 must (R1-R9), 9 should (R10-R18).
