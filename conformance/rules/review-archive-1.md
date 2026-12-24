# Review 1 of the laws of the decision archive, blind

An independent reviewer judged ARCHIVE.md version 1 on 2026-12-24, before the freeze. The reviewer is a model session that wrote neither the plan nor its generator.
It judged the plan against docs/rules.md:429-452 and against Java's `DecisionArchive`, `VersionedReplay`, `ExactValues`, `RuleOutput`, and the parts of `Kernel`, `VersionedRules` and `VersionedPlan` that these call.
It ran no build and no generator, and edited no file but this one. It read no Node source, no generator and no line of `archive.jsonl`.
The task named JSONLOGIC.md and review-jsonlogic-1.md as models of form. Neither exists in `conformance/rules/` on this branch, so the form follows VERSIONS.md and review-versions-1.md.

Line numbers below are those of the files on the branch: `DA` is `DecisionArchive.java`, `VR` is `VersionedReplay.java`, `EV` is `ExactValues.java`, `RO` is `RuleOutput.java`, `K` is `Kernel.java`.

## Verdict

**Revise.** The two files, their names and the order of writes in A1 are what Java does. A4 lists the right members and the right kinds. A5's filter and order are Java's.
But the plan never states the format that it calls "the exact text as ExactValues writes". The generator therefore cannot build the `rehashed` lines from this file alone. The answers of `read` and `replay` hold rationals, which section 2's "canonical JSON" cannot write.
The laws are silent on what a refusal is in Java's exceptions. Java refuses `allow` of the wrong kind by a `ClassCastException`, and a changed result by an `IllegalStateException`. The writer of section 5 would stop on both.
`record` accepts evidence that `read` refuses, and A1 to A3 do not say so. `identify` is claimed and never called. A6 is silent on a null `allow`, on store paths that are not read, and on three refusals.
A Node port and a draft generator appeared before this review. That must be recorded.

## Required changes (must)

**M1. State the format of ExactValues, or the generator cannot write `rehashed` and cannot judge `round trips`.** ARCHIVE.md:17-18 says only "the exact text as ExactValues writes". ARCHIVE.md:5 says the generator is written "from this file alone". ARCHIVE.md:58 claims "no model of ExactValues". That holds for `changed bytes`, but `rehashed` (ARCHIVE.md:54) must decode an entry, change a member and encode it again. That is a model of ExactValues.
The format is binary, then Base64 (`EV:20-31`):
- standard Base64 with padding, of the bytes that follow;
- a version byte `1`;
- one value: tag 0 null, 1 false, 2 true, 3 a rational, 4 a text, 5 a list, 6 a record (`EV:53-81`);
- a count as a signed big-endian 32-bit integer;
- a text as its count of UTF-16 code units, then each unit as two bytes big-endian (`EV:126-129`), so a lone surrogate is kept;
- a rational as two texts, the numerator and the denominator in decimal, in lowest terms with a positive denominator (`K:39-47`);
- record members sorted by `String.compareTo`, that is by UTF-16 code units (`EV:74`), not by code points as the canonical JSON of VERSIONS.md sorts.

*Fix:* Write this into section 2. Say that the generator holds an independent encoder of it, as `exact.py` holds one for numbers. Then `rehashed` and `round trips` may take a generator oracle. Name the trap of key order: a mapping of facts, inputs, store or documents must hold U+FFFD beside an astral name, where the two orders differ.

**M2. Enumerate what "does not read canonically" covers, and draw each.** A4 (ARCHIVE.md:34) names it in one phrase. `EV:33-44` and `:87-123` refuse each of these:
- Base64 that the decoder refuses, and Base64 that it accepts but that is not canonical, such as one without padding, which the check at `EV:39` refuses;
- a version byte other than 1;
- an unknown tag;
- trailing bytes;
- a count above the bytes left, or negative;
- a duplicate member;
- members out of UTF-16 order;
- a rational not in lowest terms, with a negative or zero denominator, with a sign `+`, a leading zero or `-0`, or with 10^10000 or more (`K:49`);
- a list or record nested at 1,000 enclosing levels (`EV:84-89`).

*Fix:* List these in A4, and give `rehashed` a least count per item. The same list applies to the release file, which `rehashed` (ARCHIVE.md:54) does not draw at all (M5).

**M3. Define a refusal by Java's exceptions, per call.** ARCHIVE.md:45 stops the writer on "anything that is no refusal", but no line says which exceptions are refusals. Java refuses by four classes:
- `record`: `IllegalStateException` wrapping an `IOException` (`DA:41-42`), for example an existing file that differs from its name (`DA:156-158`). Also `IllegalArgumentException` unwrapped from `Kernel.value` or `ExactValues.encode` (`K:466`, `K:471`, `EV:79`), since only `IOException` is caught.
- `read`: `IllegalArgumentException` (`DA:87-88`, `:123`, `:131`, `:137`, `:147`, `EV:42`); `IOException`, including `NoSuchFileException` for a missing file and `MalformedInputException` for bytes that are not UTF-8 (`DA:148-149`); and `ClassCastException` for an `allow` that is neither a text nor null (`DA:94`).
- `replay`: `IllegalArgumentException` (`VR:36`, `:45`, `K:450`), and `IllegalStateException` for a result that did not reproduce (`VR:49`).
- `list`: `IOException` when `decisions` exists but is no directory (`DA:78`). Section 2 names no stage for a refused listing.

*Fix:* Name these classes as the refusals of each call, and add a stage `list`. Then a `StackOverflowError` or a `NullPointerException` stops the writer. Without this, the `ClassCastException` of an `allow` of kind number stops the writer, or is counted silently.

**M4. Define how a rational stands in an answer.** Section 2 (ARCHIVE.md:20) answers a value "as canonical JSON text". The answer of `read` holds `facts` and `result`, and of `replay` the result and the stored values. All are rationals by `Kernel.value` (`K:457`), for example 1/3. Canonical JSON has no form for them. A3 says "the evidence that was recorded", but a read answers it normalized: `5`, `5.0` and `50e-1` all read as 5/1.
*Fix:* State the form of a rational in an answer, such as its ExactValues text, or a pair of numerator and denominator. Say that A3 answers the evidence after `Kernel.value`, not as sent. State how the harness hands a JSON number to Java, for example as a `BigDecimal` and never as a `Double` (`K:457` calls `number.toString()`).

**M5. `record` writes what `read` refuses, and A1 to A3 are silent on it.** `record` checks nothing beyond the encoding (`DA:31-44`). Each of these is written, and then refused by `read`:
- a null `release` or `selector` (`DA:56`, `:58`; refused at `:136`);
- null `facts`, `inputs` or `store`, since `Kernel.value(null)` is null (`K:456`; refused at `:131`);
- documents that hold a null value, since the type `Map<String, String>` admits it (refused at `:123`);
- facts nested deeper than the 1,000 levels that `decode` admits, since `encode` has no bound (`EV:20-31` against `EV:89`).

A refused `record` can also leave a file. The release file is written at `DA:36` before the entry is encoded at `DA:37`, so facts that `Kernel.value` refuses leave the release file behind.
`record` does not check that `documents` load, that they give `release`, or that `allow` and `store` are paths (`RO:205-211` runs only at replay). A1's "writes exactly the two files" must say this.
*Fix:* State in A1 what `record` checks and what it leaves. Add a group `unreadable records` with a generator oracle: the record answers its files, and a read of them is `invalid` at `read`. Add a line of facts that `Kernel.value` refuses, whose answer names the release file left behind. This is also a place for the person (P1).

**M6. A2's second sentence and `identify` have no line.** ARCHIVE.md:42 gives a `record` line only the evidence, with no `files`, so no line can hold an existing file that differs from its name. `repeats` (ARCHIVE.md:50) draws only a clean repeat. A1 claims `identify` (ARCHIVE.md:31), but `call` (ARCHIVE.md:40) has no value `identify`.
Java decides three things here that A2 does not state:
- an existing release file that differs refuses before the decision is written;
- an existing decision file that differs refuses after the release file is written;
- in both cases the file stays as it was (`DA:156-159`).

*Fix:* Let a `record` line hold `files` before the call, and answer the files after it. Add lines for each case above, and for a directory standing at a file's name. Add the call `identify`, at least 30 lines, whose answer must equal the identifier of a `record` of the same evidence. Add a line where `identify` refuses and `record` leaves the release file (M5).

**M7. A6 is silent on a null `allow`, on unread paths, and on three refusals.** `VR:41-58` decides these:
- `allow` null, or absent, gives `allowed` true and every store path read (`VR:52`). A6 says "with `allow` read as a Boolean".
- Store paths are read only when allowed (`VR:54`). A bad store path of a refused decision does not refuse the replay. A6's "a path that does not read refuses" must say so.
- A store path whose value is null refuses, since `field` requires a value that is not null (`K:542`). So does a path of invalid form (`RO:207-208`), and the root `$` given to `allow` (`K:450`).
- A trusted set that is given but empty refuses every replay (`VR:35`). An absent set checks no trust (`VR:28-30`). The line must keep the two apart. The command line cannot express an empty set (`VR:25`).
- A6 leaves out three refusals: documents that fail to load (`VR:43`, `VersionedRules.java:70-76`), an unknown selector (`VersionedRules.java:106-107`), and facts that `Kernel.bind` refuses (`VersionedPlan.java:89`).

*Fix:* State each point in A6, and give `replays` (ARCHIVE.md:56) a least count for each, with a control:
- `allow` null; `allow` false with a store path that does not read; `allow` naming a number;
- `allow` `$`; `allow` of invalid form `a..b`;
- a store path to a null fact; the store path `evidence`, as in docs/rules.md:411;
- trusted absent, trusted `[]`, and trusted holding the release among others;
- documents that do not load; an unknown selector; facts with a member more than the inputs.

**M8. The archives of the lines cannot express what A4 and A5 test.** `files` maps a path to "its text" (ARCHIVE.md:43). That cannot hold bytes that are not UTF-8, a directory at a file's name, a non-file entry, or `decisions` as a regular file. A5 needs these (ARCHIVE.md:55, "non-file names"). `changed bytes` (ARCHIVE.md:52) needs them too: a changed byte of 0x80 or above fails in Java's decoding as UTF-8 (`DA:148`), before the hash. Node may read it with a replacement character instead.
*Fix:* Give `files` a form for bytes, such as Base64, and a form for a directory. State that both builds refuse a file that is not UTF-8 at `read`. Draw a changed byte that stays a Base64 character, one that is ASCII but not Base64, and one that is not UTF-8. Add the `listings` lines for `decisions` as a file, an empty `decisions`, a directory named by a valid id, and a temporary file `decision-x.tmp`.

**M9. Record the provenance before the freeze.** ARCHIVE.md:4 says no build had run a line. ARCHIVE.md had mtime 13:30:24 UTC. These files appeared while this review ran:
- `node/rules/src/archive.ts` and `archive-files.ts` at 13:31:43;
- `conformance/rules/generator/archive.py` at 13:32:31;
- `conformance/rules/archive.jsonl` at 13:32:31, with 180 lines.

The least counts of section 5 sum to 800 lines. The reviewer read none of these files.
*Fix:* As VERSIONS review 1, M7, record the times in the freeze, and that the generator was not written from Node's source. Record the sha256 of `archive.jsonl`, `archive.py` and `archive_files.py`, the Python and JDK versions, and the commit of Java that wrote the answers (ARCHIVE.md:60 promises this; nothing is recorded yet).

**M10. Name the places where the laws take Java's behaviour without docs/rules.md.** docs/rules.md:444-446 states three things: replay verifies the addresses, it compares the exact result, and an optional trusted set. It says nothing on the following:
- the ExactValues format and its key order (M1);
- what `record` accepts (M5);
- a null `allow` (M7);
- a null stored value (M7);
- the refusal of a `ClassCastException` (M3);
- what `decisions` lists (S2).

The laws then fix Java's present code, not a definition. *Fix:* As VERSIONS review 1, M3: list each as a choice in section 4, and freeze after the person decides the places below and docs/rules.md states them.

## Changes that should be made (should)

**S1. The order of the checks of `read`.** All of A4 refuses at `read`, so the order does not decide a stage. It does decide which file a line must hold. Java checks `format`, then `documents`, then reads the release file, and only then `release`, `selector`, `facts`, `inputs`, `allow` and `store` (`DA:86-95`). So a decision with a bad `selector` and a missing release file fails on the file.
`documents` must also be a valid identifier (`DA:147`), which A4 does not say. *Fix:* State the order and the identifier check. Draw a `rehashed` decision whose `documents` is upper-case hex, a path, or the identifier of a decision file.

**S2. A5 details.** `Files.isRegularFile` follows a symbolic link (`DA:79`). A listed file is not read, so a corrupt file is listed. A missing `decisions` lists nothing even when `releases` exists. *Fix:* Say "without reading them" in A5. Exclude links from the lines or state them.

**S3. Members of the entry.** An absent `result` reads as null (`DA:94`, `entry.get`), as `allow` does. A4 says only that "`result` may be any value". `facts` may hold any value; its kinds are judged at replay by `Kernel.bind`. *Fix:* State both.

**S4. The stored values are a mapping without order.** `store`, `inputs` and `documents` pass through `Map.copyOf` (`DA:126`). Its order of iteration changes from one JVM to the next, so the order of `projected` changes too (`VR:54`). The printed `Replay` of the command line (`VR:24`) may then differ between runs of the same archive. *Fix:* Compare these as mappings, and say so in section 6.

**S5. What the java oracle judges.** `records`, `round trips`, `rehashed` and `replays` take Java's answer (ARCHIVE.md:49-56). Java passes them by construction, as VERSIONS review 1, M6 found. Section 1 asks whether each build reads "each other's archive", but Java never reads an archive that Node wrote. That follows only from equal bytes in `records`. *Fix:* Say both in section 3. Let the generator check, for each answered `record`, that the sha256 of each text is its name and that the entry decodes to the evidence. That check needs M1's encoder.

**S6. Section 6 and section 7.** H2 can fail only before the freeze (ARCHIVE.md:66), so after the freeze it holds by construction. Say so. Say whether a Java line slower than 2 seconds also counts as a difference, and whether the 2 seconds include `VersionedRules.load` at each replay.
In section 7, "that is S3" (ARCHIVE.md:73) names no document. `Files.move` is not atomic, since it has no `ATOMIC_MOVE` (`DA:167`). The folder is not synced. The temporary file is named `decision-*.tmp` in `releases/` too (`DA:160`). State these, or drop "moved into place".
Pin the sha256 of the `versions.jsonl` whose runs the records take (ARCHIVE.md:58). Its V3 lines have Java's oracle, not Python's (VERSIONS review 1, M6).

**S7. Drawn texts.** Draw lone surrogates and astral characters in `release`, `selector`, the names and values of `inputs` and `store`, and in document texts. ExactValues keeps them as UTF-16 units (`EV:125-129`). A JavaScript encoder that goes through UTF-8 would lose them. Draw a member named `__proto__` in facts, inputs and store.

## Places for the person

- **P1. Evidence that cannot be read again.** `record` writes evidence that `read` refuses (M5), and answers its identifier as if the record succeeded. A business row can then name evidence that no audit can open. In a medical setting this is a silent loss of evidence. Should `record` check every member as `read` does, and refuse before it writes? Should it bound the nesting of facts as `decode` does (`EV:84`)?
- **P2. An orphan release file.** A refused record leaves a release file (`DA:36-37`). It is harmless by its address, but it is not listed and not cleaned. Should `record` encode the entry before it writes anything?
- **P3. A corrupt file blocks every later record.** An existing file that differs from its name refuses every record of that release or that evidence, for good (`DA:156-158`). Java does not repair it. Failing closed may be right, but the person should decide it, and how an operator is told.
- **P4. A record without `allow`.** A null `allow` replays as allowed, and every store value is read (`VR:52`). A decision archived without a verdict then reproduces as accepted. Is that the meaning wanted, or must a versioned binding always archive an `allow`?
- **P5. `allow` of the wrong kind.** `read` refuses it by a `ClassCastException` (`DA:94`), while every other member is refused by `IllegalArgumentException` with its name. Should Java check `allow` as it checks the other members?
- **P6. A null stored value.** A store path whose value is null refuses the whole replay (`K:542`). So the archive can never replay a decision that stored a null. Is that consistent with the binding that stored it?
- **P7. An empty trusted set.** `replay(archive, id, Set.of())` refuses every decision, and the command line cannot express it (`VR:25`). Keep it, or refuse an empty set as a caller's error?
- **P8. The listing reads nothing.** `decisions` lists corrupt files and files behind links (`DA:79`). Should it verify them, or should docs/rules.md say that it does not?

## What the plan does well

The two content addresses, their folders and the release written before the decision are exactly Java's. A4's members and kinds match `DA:86-95`, and its rule that the read refusal comes before trust matches `VR:34-36`. The groups whose class rests on a changed hash need no model and are sound. The rule that a line is never changed to make a run pass is kept.

**Counts:** 10 must-fix (M1–M10), 7 should-fix (S1–S7), 8 places for the person (P1–P8).
