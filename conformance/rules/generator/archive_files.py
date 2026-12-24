"""The second pass of ARCHIVE.md §5: checks H3 on the answered record lines of archive.jsonl, builds the archives
of the read, list and replay lines from them, and appends those lines. Run it after WriteArchiveAnswers has
answered the records, then run the writer again."""
import base64
import json
import random
import sys

from archive import TARGET
from archive_evidence import entry_of, exact_of, files_of, hash_of, read_answer
from archive_names import listings, names_changed
from archive_rehashed import EACH, canonical_refusals, controls, member_refusals, release_refusals
from archive_replays import replays

SEED = 20261227
BASE64 = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
OUTSIDE_BASE64 = "!#*-_.~ "
CHANGED_BYTES = 150
CONFLICTS = 20
#: Deeper than any value of a line, whose nesting the encoder follows by recursion.
LINE_NESTING = 20_000


def release_id(record):
    return hash_of(record["releaseFile"])


def archive_files_of(record):
    return {f"decisions/{record['evidence']}": record["decision"], f"releases/{release_id(record)}": record["releaseFile"]}


def line(law, group, label, call, record, oracle="java", **fields):
    row = {"law": law, "group": group, "label": label, "oracle": oracle, "call": call,
           "files": fields.pop("files", archive_files_of(record)), "evidence": fields.pop("evidence", record["evidence"])}
    row.update(fields)
    return row


def require_identities(records):
    """H3: each answered record's files are the generator's own encoding of its evidence."""
    for record in records:
        if files_of(record) != (record["releaseFile"], record["decision"], record["evidence"]):
            raise SystemExit(f"H3 fails on {record['id']}: Java's files differ from the generator's encoding")


def changed_file(chance, text, kind):
    place = chance.randrange(len(text))
    if kind == 0:
        return text[:place] + chance.choice([sign for sign in BASE64 if sign != text[place]]) + text[place + 1:]
    if kind == 1:
        return text[:place] + chance.choice(OUTSIDE_BASE64) + text[place + 1:]
    data = bytearray(text.encode("ascii"))
    data[place] = chance.choice([0x80, 0xC3, 0xFF])
    return {"base64": base64.b64encode(bytes(data)).decode("ascii")}


def changed_bytes(chance, records):
    rows = []
    for index in range(CHANGED_BYTES):
        record = records[index % len(records)]
        files = archive_files_of(record)
        path = next(name for name in files if name.startswith("decisions/" if index % 2 else "releases/"))
        files[path] = changed_file(chance, files[path], index % 3)
        rows.append(line("A4", "changed bytes", f"a changed byte of {path.split('/')[0]}, kind {index % 3}", "read",
                         record, oracle="generator", files=files, **{"class": "read"}))
    return rows


def rehashed_line(record, label, decision, release=None, expected=None):
    files = {f"releases/{release_id(record)}": record["releaseFile"], f"decisions/{hash_of(decision)}": decision}
    if release is not None:
        files[f"releases/{hash_of(release)}"] = release
    stated = {"expected": expected} if expected is not None else {"class": "read"}
    return line("A4", "rehashed", label, "read", record, oracle="generator", files=files, evidence=hash_of(decision),
                **stated)


def rehashed(chance, records):
    rows = []
    for record in chance.sample(records, EACH):
        entry = entry_of(record, release_id(record))
        texts = canonical_refusals(entry) + member_refusals(entry)
        rows += [rehashed_line(record, label, text) for label, text in texts]
        rows += [rehashed_line(record, label, text, expected=answer) for label, text, answer in controls(entry, record)]
        for label, release in release_refusals(record):
            rows.append(rehashed_line(record, label, json_free_entry(record, release), release))
    return rows


def json_free_entry(record, release):
    """The decision file of a record whose documents name another release file."""
    from exact_text import exact_text
    return exact_text(entry_of(record, hash_of(release)))


def conflicts(chance, records):
    """A record into an archive that holds another text or a folder under its name, which it refuses (A2, C3)."""
    rows = []
    for index, record in enumerate(chance.sample(records, CONFLICTS)):
        path = [f"decisions/{record['evidence']}", f"releases/{release_id(record)}"][index % 2]
        content = {"folder": True} if index % 4 >= 2 else "changed"
        row = {key: value for key, value in record.items()
               if key not in ("id", "decision", "releaseFile", "evidence", "runs", "altered", "invalid")}
        rows.append({**row, "law": "A2", "group": "conflicts", "label": f"a record over a changed {path.split('/')[0]}",
                     "oracle": "generator", "files": {path: content}, "class": "record"})
    return rows


def main():
    sys.set_int_max_str_digits(0)
    sys.setrecursionlimit(LINE_NESTING)
    chance = random.Random(SEED)
    lines = [json.loads(text) for text in TARGET.read_text(encoding="utf-8").splitlines() if text.strip()]
    kept = [row for row in lines if row["call"] in ("record", "identify") and "files" not in row]
    answered = [row for row in kept if row["call"] == "record" and "evidence" in row]
    require_identities(answered)
    distinct = list({row["evidence"]: row for row in answered if row["group"] == "records"}.values())
    added = [line("A3", "round trips", "a read", "read", record, oracle="generator", expected=read_answer(record))
             for record in distinct]
    added += changed_bytes(chance, distinct) + names_changed(chance, distinct, line, archive_files_of, release_id)
    added += rehashed(chance, [row for row in distinct if not row.get("altered")])
    added += listings(chance, distinct, line) + replays(chance, distinct, line) + conflicts(chance, distinct)
    rows = kept + added
    texts = [json.dumps({"id": f"a{index:04d}", **{key: value for key, value in row.items() if key != "id"}},
                        ensure_ascii=True) for index, row in enumerate(rows)]
    TARGET.write_text("\n".join(texts) + "\n", encoding="utf-8")
    print(len(texts), "lines")


if __name__ == "__main__":
    main()
