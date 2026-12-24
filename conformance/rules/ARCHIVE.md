# Laws of the decision archive, stated before the run

This file is a pre-registration, as [LAWS.md](LAWS.md) is one for single rules and [VERSIONS.md](VERSIONS.md) for versions. It states what Node's decision archive and its replay must keep, how the cases are made, what is measured, and when a run fails.
Version 1 was written on 2026-12-24. An independent review judged it blind ([review-archive-1.md](review-archive-1.md)). Version 2 took in its required changes, and a second blind review judged that ([review-archive-2.md](review-archive-2.md)). This is version 3, which takes in the second review's required changes.
Node's archive is written from Java's `DecisionArchive` and `VersionedReplay` and from docs/rules.md, "Archive". The generator imports no code of either build; section 7 states who wrote it and from what.
From the freeze of section 5 on, a change is an amendment at the end of this file, with its date and reason. A line above the amendments must then not be rewritten.

## 1. The question

Does Node's archive write the same files, under the same identifiers, as Java's `DecisionArchive`, and does it read, list and replay an archive with the same answer as Java?

The archive is evidence of a decision that may later be audited, also in the medical field. An archive that one build writes must therefore be read by the other, byte for byte, and a changed file must be refused by both.

## 2. Terms

- **Exact text.** ExactValues writes a value as standard Base64 with padding of these bytes: a version byte `1`, then one value. A value is a tag byte and its content:
  - 0 null, 1 false, 2 true;
  - 3 a rational, as two texts, its numerator and its denominator in decimal, in lowest terms with a positive denominator;
  - 4 a text, as its count of UTF-16 code units, then each unit as two bytes, big-endian, so a lone surrogate is kept;
  - 5 a list, as its count and its values;
  - 6 a record, as its count and its members, each a text and a value, sorted by UTF-16 code units, not by code points.

  A count is a signed 32-bit integer, big-endian. The generator holds an encoder of its own of this form, written from this paragraph.
- **A canonical read.** A text is read only when it is exactly the text that ExactValues writes of the value it reads to. That refuses, among others: Base64 that is not standard or lacks its padding; a version byte other than 1; an unknown tag; trailing bytes; a count that is negative or above the bytes left; a duplicate member; members out of order; a rational not in lowest terms, with a sign `+`, a leading zero, `-0`, or a denominator that is not positive; a numerator or denominator of more than 10,000 digits, the bound of BOUNDS.md W1; and a list or record inside 1,000 others.
- A **record** stores one decision. Its **evidence** is `release`, `documents` (the release documents by name), `selector`, `facts`, `result`, `inputs` (a description by input name), `allow` (a result path, or none) and `store` (a result path by property).
- The **release file** is `releases/<id>`, the exact text of the documents as a record of texts, named by the SHA-256 of its UTF-8 bytes in lower-case hex.
- The **decision file** is `decisions/<id>`, the exact text of the entry, named by the SHA-256 of its bytes: that name is the **evidence identifier**. The entry is a record of `format` (`hexagon-decision/1`), `release`, `documents` (the release file's identifier), `selector`, `facts`, `result`, `inputs`, `allow` and `store`.
- A **replay** reads a decision, loads its documents as VERSIONS.md loads a release, runs the selector on the facts, and answers the release, the result with its `evidence` member, whether `allow` holds, and the stored values.
- An **answer** is a value, or `invalid` with its stage: `record`, `identify`, `read`, `list` or `replay`. A value in an answer is JSON as LAWS.md §1 writes it, a rational as `{"$number": "n/d"}`, and a line writes every number of its evidence so. A file's text is answered as it is.
  - A record answers `decision`, `releaseFile` and `evidence`. A refused record also answers `left`: every path of the archive after the call, a folder as `folder` and a file as the SHA-256 of its bytes. So a refusal shows that it wrote nothing new and changed no file.
  - `identify` answers the identifier, a list the names, a read the members `release`, `documents`, `selector`, `facts`, `result`, `inputs`, `allow` and `store`, and a replay the members `release`, `result`, `allowed` and `projected`.

## 3. Hypotheses

- **H1.** On every line of `archive.jsonl`, Node gives the answer that the line states.
- **H2.** On every line whose class section 5 lets the generator state, Java's answer has that class. Before the freeze the writer checks this; after it, H2 holds by construction.
- **H3.** On every answered `record` line, each file is named by the SHA-256 of its text, and the decision file reads, by the generator's own reading of section 2, to the entry of the evidence.

Java writes the answers of the lines whose oracle is `java`, so Java passes them by construction. That Node reads an archive Java wrote follows from equal bytes in `records`; Java never reads an archive that Node wrote.

## 4. The laws

| Law | Statement |
|---|---|
| A1 Identity | A record encodes the release file and the entry first, and refuses at `record`, writing nothing, when a read of A4 would refuse that evidence (C1). It then writes the release file and then the decision file, each to a temporary file `decision-*.tmp` that is moved to its name, and answers the identifier. A record does not check that the documents load, that they give `release`, or that `allow` and `store` read. `identify` answers the identifier that a record would answer, without writing or reading a file, and refuses the evidence that a record refuses by C1. |
| A2 Idempotence | A second record of the same evidence answers the same identifier and changes no file. A record whose file exists already reads it and refuses at `record`, leaving it as it is, when it differs from its name or is no file: a release file before the decision is written, a decision file after the release file was written (C3). |
| A3 Round trip | A read of a recorded identifier answers the evidence as the values that ExactValues reads: numbers as rationals, so `5`, `5.0` and `50e-1` read alike; an absent `result` or `allow` as null. |
| A4 Integrity | A read refuses at `read`, checking in this order: an identifier that is not 64 lower-case hex digits; a decision file that is missing, is no file, is no UTF-8 or differs from its name; a text that does not read canonically (section 2); an entry that is no record; a `format` other than `hexagon-decision/1`; a `documents` that is no text, or not 64 lower-case hex digits; the release file, by the same checks, which must read to a record of texts; then `release` and `selector` that are no texts; `facts` that is no record; `inputs` that is no record of texts; `allow` that is neither a text nor null (C2); and `store` that is no record of texts. A member beyond these is ignored; `facts` and `result` may hold any value. |
| A5 Listing | `decisions` lists the names of the regular files under `decisions/` that are 64 lower-case hex digits, sorted, without reading them, so a changed file is listed (C8). It lists nothing when the folder is missing, and refuses at `list` when `decisions` is no folder. |
| A6 Replay | A replay refuses at `read` by A4 first. With trusted releases given, it refuses at `replay` when the archived release is not among them; an empty set refuses every replay, and no set checks nothing (C7). It refuses at `replay` when the documents do not load, when they load to another release, when the selector is unknown, when the facts do not bind to its inputs (a fact beyond the inputs refuses too), when the run refuses, and when the result differs, as exact text, from the archived one. A result that is no record would refuse after that, also with a null `allow`; no run of a release answers one, so no line reaches it. Otherwise `allowed` is true when `allow` is null (C4), and else the Boolean at its path in the result with its `evidence`; a path of another kind, of invalid form, that does not read, or `$`, refuses. Only when allowed, each store path is read, and one that does not read or reads null refuses (C6). |

### 4.1 Choices the laws take

Each is Java's behaviour unless said otherwise. A person decides them, and docs/rules.md, "Edge cases of the archive", states each. The person has been away since 13:32 Zurich time and asked that started work be finished. So these hold as the recommended choice of the open card, provisional until the person confirms or changes them; a change is an amendment, and its lines then change with it.

- **C1.** A record refuses evidence that a read would refuse, before it writes anything. Through the typed surfaces of Java and Node, such evidence is a release or selector of null; facts, inputs, store or documents of null; a description, store path or document that is no text; and a value nested past the bound of §2. Java wrote such evidence, and an orphan release file, before; it now refuses. An `allow` or a release of another kind cannot pass the typed surfaces, so C2 judges a read of such a file instead.
- **C2.** An `allow` of another kind is refused at `read` with its name, as the other members are. Java refused it by a `ClassCastException` before.
- **C3.** A changed file fails closed: every later record of that release or evidence refuses, and nothing repairs it.
- **C4.** A record without `allow` replays as allowed, and reads every store path.
- **C5.** The values of `documents`, `inputs` and `store` are mappings without order; an answer compares them as mappings.
- **C6.** A stored null refuses the replay.
- **C7.** An empty set of trusted releases refuses every replay.
- **C8.** The listing reads no file.

## 5. The cases

`generator/archive.py`, with a fixed seed, writes the `record` and `identify` lines of `archive.jsonl`. A line holds an `id`, the `law`, a `group`, a `label`, an `oracle`, a `call`, and for a stated class its `class`.

- A `record` or `identify` line holds the evidence, and may hold `files` that stand before the call. A record answers the decision file's text as `decision`, the release file's as `releaseFile`, and the identifier as `evidence`.
- A `read`, `list` or `replay` line holds the archive as `files`, a mapping from a path such as `decisions/<id>` to its text; a value `{"base64": "…"}` holds bytes, and `{"folder": true}` a folder. A `read` or `replay` line names its `evidence`, and a replay may name `trusted` releases.

`WriteArchiveAnswers` answers every line by Java's archive. `generator/archive_files.py` then builds the archives of the other groups from the answered `record` lines and checks H3 on them, and the writer runs again. The writer stops when Java's answer differs from a stated class, and on any throw that is no refusal. The refusals are, by call:

- `record` and `identify`: `IllegalArgumentException`, and `IllegalStateException` that wraps an `IOException`;
- `read`: `IllegalArgumentException` and `IOException`, `NoSuchFileException` and `MalformedInputException` among them;
- `list`: `IOException`;
- `replay`: `IllegalArgumentException`, and `IllegalStateException` of a result that did not reproduce.

Such a stop is a finding before the freeze, recorded here.

| Group | Oracle | Least lines | What it draws |
|---|---|---|---|
| records | java, H3 | 150 | the evidence of runs of `versions.jsonl` that answer a value, with drawn `inputs`, `allow` and `store`; evidence with facts and results of every kind: rationals such as 1/3, lists, records, lone surrogates, astral characters, `__proto__`; and 5 whose every mapping holds U+FFFD, U+FFFF and U+1F600, whose code point order is not their UTF-16 order (A1) |
| identities | generator | 30 | `identify` of a recorded evidence, which must answer its identifier (A1) |
| refused records | generator: `invalid` at `record` | 30 | each refusal of C1, also by `identify` (A1, C1) |
| repeats | generator | 30 | a record repeated in one archive, which answers its identifier and files (A2) |
| conflicts | generator: `invalid` at `record` | 20 | a release or decision file standing changed, or a folder, at its name (A2, C3) |
| round trips | generator | 150 | a read of each recorded archive, answered by the generator's reading (A3) |
| changed bytes | generator: `invalid` at `read` | 150 | one byte of a decision or a release file changed, its name kept: to another Base64 character, to ASCII outside Base64, to bytes that are no UTF-8 (A4) |
| changed names | generator: `invalid` at `read` | 40 | identifiers of 63 or 65 digits, in upper case, a path, the empty text; a missing or folder decision or release file (A4) |
| rehashed | generator | 120 | a decision or release file re-encoded and renamed to its SHA-256, at least 5 for each refusal of a canonical read and of A4's members, 6 refusals of a release file, and controls that read, among them a list inside 999 others and a numerator of 10,000 digits at the edges of §2 (A4) |
| listings | generator | 30 | folders with valid, invalid and temporary names, a folder named as an identifier, `decisions` as a file, empty, or missing (A5) |
| replays | java; generator: `invalid` at `replay` | 150 | a replay of each recorded archive, and with a drawn set of trusted releases; archives the generator writes from a record of a run of `versions.jsonl` with one member changed, at least 5 for each refusal of A6 that a run can reach and for C4 and C7; at least 5 not allowed with a store path that does not read; and 10 with the facts of a run that `versions.jsonl` refuses by a guard (A6) |

The facts and results of the records come from `versions.jsonl`, frozen as VERSIONS.md Amendment 1 states; its run lines have Python's oracle.

## 6. The measure and the stop

- **Measure.** The count of lines on which Node's answer differs from the line's answer: a text exactly, a value as canonical JSON with mappings compared without order (C5), a refusal by its stage. Each line is timed in Node and in Java's test, a replay with its load, and a line slower than 2 seconds counts as a difference in either.
- **Stop.** A run with a difference is a finding. It is recorded as an amendment with its cause, and the fix is judged by the same lines. A line is never removed or changed to make a run pass.
- **H2 or H3 fails** when the writer or the second pass stops; this is settled before the freeze, by a fix of Java or of the generator, recorded here.

## 7. What this does not claim

- It does not claim that the archive is authentic: as docs/rules.md states, it relies on identifiers kept elsewhere and on the file system's access control.
- It does not test concurrent records from two processes, a crash between the two files, or durability. Java moves a file into place without an atomic move and syncs no folder; Node links it into place.
- It does not test symbolic links.
- Some refusals that A1 and A6 name reach no line: facts, inputs or store of another kind than a mapping and an `allow` of another kind cannot pass the typed surfaces of a record, and no run answers a result that is no record.
- The lines of a run that refuses take their archived result from another run, so they would refuse at `replay` by the comparison too. They show that such facts refuse, not that the guard alone refuses them.
- A successful record answers no `left`, so a stray temporary file is seen only on a refused one.
- C6 has no line: no result of `versions.jsonl` holds a null, so no recorded replay reads one. It holds by the law and by Java's code.
- It covers only the drawn lines. For the group whose oracle is `java`, a defect that Java and Node share is not found there.
- It does not judge how a binding feeds a record, nor the system property `hexagon.archive.dir`; that is slice S3 of the plan of DH-Node.
- **Provenance.** One author, a Claude session, wrote this file, the generator, the Node port and the Java changes. The reviewers read none of the Node sources.
  - Version 1 was written at 13:30 UTC. Before its review ended, a Node port (`archive.ts`, `archive-files.ts`) and a first generator with 180 lines had been written from Java's sources and this file.
  - Version 2 and its generator were written after 13:35 UTC. The author had written the Node port and read Java's sources, so the generator is no blind oracle of either. Its encoder `exact_text.py` follows §2 alone and imports nothing. The choice of refused records follows the typed signatures of the two builds.
  - With version 2, Java's `DecisionArchive` changed: a record refuses unreadable evidence before it writes (C1), and an `allow` of another kind is refused by its name (C2). Node was changed alike.
  - Version 3 was written by 14:05 UTC by the same author, after review 2, and its last fixes after review 3 ([review-archive-3.md](review-archive-3.md)). The generator gained the order records, the edge records and controls of §2, the replays of review 2's R3, R6 and R18, and more refusals of a release file. The Java harness answers `left` for a refused record, runs in a thread of a 512 MiB stack, reads lines nested to 4,000 levels, and stops on an `IllegalStateException` that wraps no `IOException`. `DecisionArchive` did not change in version 3.
  - Review 3 asked for three small fixes (N1 to N3) and judged the rest resolved. The author made them and froze without a fourth review, as Amendment 1 records.
  - No Node line has run. The freeze records the hashes and versions.

## Amendments

### Amendment 1: the freeze (2026-12-24)

- **Why.** Review 3 judged R1 to R9 of review 2 resolved but for three small fixes, N1 to N3: the edge of the bounds on the record side, the sentence on the choices, and the provenance of version 3. They are made: records at 999 others and refusals at 1,000 others, a record and a read of 10,000 digits in a numerator and in a denominator, §4.1 and §7. The author froze without a fourth review, since each fix is a line that Java answers as stated and a sentence. A reader may judge that by review-archive-3.md and this file.
- **The choices.** C1 to C8 hold as the recommended choice of the open card, provisional until the person confirms them, as §4.1 states.
- **Open Should items.** Review 3's N4 is done; N5 to N7 are stated in §7. Of review 2's, R13 is done: the Java harness stops on an `IllegalStateException` that wraps no `IOException`. R12, R14, R16 and R18 stay as review 3 lists them; none changes an answer.
- **Before the freeze.** No Node line ran. Java's `ArchiveCasesTest` ran, which judges Java by the lines it answered and by the generator's statements.
- **The hashes.** `archive.jsonl` has 1,362 lines, sha256 80259ba104238e5ed2032b49a31bf9065b713aac75eeaa3642413be0989e8d22. The generator: `archive.py` e82e7eef8ce1922e3740e8dc9fe052be6098db78e7fa4c510cf455a7be3d501c, `archive_evidence.py` 59228a092a2299511b4cf1522e7d19decbc6aca3703a0f366c4848e53301c622, `archive_files.py` 5ef99e4658c8b4487f7f8e8144ef1e92603e8ae4f425ecf3e293e500be3c8671, `archive_names.py` 0646544c9acf8a2a328ad58ad8cc4ab66fe9d029260a13a79da1479639727862, `archive_refusals.py` 24961461cac3c15bec199bf587de0a9a5eb906f654e34d872c91515754dc99e3, `archive_rehashed.py` 4e8473d6718f7fdff7632c3daaaa5299f5ebc902021e7c006c58a00d4012238e, `archive_replays.py` 70d499025c5bab031dd84924eccc3db0b26088aaf756204f3871d25b213abf30, `exact_text.py` e7830caba1d6680c39d440e43d114f1d0ea980fb1de517b243d8f46e85fc1baf. Java: `WriteArchiveAnswers.java` 100cca328ee368e75b6230a064b05fd6003f9fbddd83b20934dc71af5ca3259d, `ArchiveLines.java` 299250c5e81d222c94ad4feda48a805af28d0667aa1b9728321d9265f3599c36, `DecisionArchive.java` 2e288eadaed370667e92ace2fae815591e6bd7fa2ef84d5f97f6135b893ba550. The source `versions.jsonl` is 60c4dfa3df67b7cc4a586198daa911f2c5a2d562789db28040f49e5b31d666cf, as VERSIONS.md Amendment 1 froze it.
- **Versions.** Python 3.13.18, OpenJDK 21.0.13.1, Node v22.24.0.

### Amendment 2: the run (2026-12-24)

- **The run.** Node's test read the 1,362 frozen lines of `archive.jsonl`, whose hash Amendment 1 records, unchanged.
- **H1, a fault of Node's harness.** The first run found 3 differences, all lines with a fact of 10,000 digits written as `{"$number": "999…"}`. Node's harness read such a fact by `Rational.parse`, which bounds the digits of a literal of a rule. Java's harness reads it by its integers. The harness refused the evidence before Node's archive saw it, so the archive itself was not judged. The harness now reads every `$number` by its integers, as Java's does. No line and no source of the archive changed.
- **The result.** Node then answered every line as it states: 0 differences, and no line slower than 2 seconds. The whole file took about 3 seconds. Java's `ArchiveCasesTest` answers every line as written. H1, H2 and H3 of §3 hold on these lines.
- **What this shows.** Node's archive writes the same files under the same identifiers as Java's, and reads, lists and replays an archive alike, on the drawn lines and within §7's limits.

### Amendment 3: the code review (2026-12-24)

An independent code review of the pull request read the code of both builds and probed inputs that the frozen lines do not reach. It found four faults of Node's archive and one of both builds. Each is fixed, and each that a line can state is a line of `archive-findings.jsonl`, which `generator/archive_findings.py` writes from the frozen `archive.jsonl` and Java answers. `archive.jsonl` did not change.

- **F10, two writers of one process.** Node named its temporary file by the process id and the time. Two threads that recorded the same decision in the same millisecond took one name: 10 of 600 records answered, the rest refused or crashed. Java's `Files.createTempFile` gives each writer its own name. Node now names it by a random UUID, treats only a target that exists as written, and removes only its own temporary file. No line can state two threads, so `node/rules/test/archive-writers.test.ts` records 100 folders from two threads at once; it failed before the fix and passes after it.
- **F11, a failure of the file system at record.** Node let such an error through, as an archive whose folder `releases` or `decisions` is a file shows. Java refuses it as "Could not preserve decision evidence". Node now does the same. Lines f000 and f001 state it: Node crashed on them before the fix.
- **F12, a symbolic link in `decisions/`.** Java's listing follows a link to a regular file, and Node's did not. Node now follows it as Java does. Line f004 states a link to a decision and a dangling link, which is left out. The harnesses of both builds now write a link as `{"link": target}`.
- **F13, a crafted number in a read.** A rehashed decision may hold a rational of many digits. Both builds reduced it before the bound of 10,000 digits refused it; Node took 15 seconds for 80,000 digits and Java 1.4. Both decoders now refuse a text of more than 10,001 characters before they read it. Lines f002 and f003 state 20,000 and 80,000 digits, each refused at read within the time of §6.
- **Also fixed, without a line.** Node resolves a relative archive folder once, as Java does, so a later change of the current folder does not move the archive. A function named by a participle, `reproduced`, is now `replayOf`.
- **The re-check of the fixes.** A second review confirmed the fixes and the length check in both decoders, a sign and 10,000 digits still decoding. It found that the fix of F10 had moved the write of the temporary file out of the block that removes it, so a write that fails, such as on a full disk, left the file behind where Java removes it. The write is back inside that block. No line can fill a disk.
- **Plausible, not tested.** A file system without hard links would make every record of Node refuse, where Java's move works. No machine of the project has such a file system.
- **The run.** Java's `ArchiveCasesTest` and Node's `archive.test.ts` answer every line of both files as written. The full builds pass: Maven with 1,413 tests and Node with 156. `archive-findings.jsonl` has 5 lines.

### Amendment 4: the person's decision (2026-12-24)

- stibe chose "as Java, with two alignments" on the card at 21:59 Zurich time. C1 to C8 hold as frozen; no statement and no line changes. The word provisional in §4.1 and Amendment 1 no longer holds.
