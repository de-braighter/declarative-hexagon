"""The second pass of ARCHIVE.md §5: builds the archives of the read, list and replay lines from the answered
record lines of archive.jsonl, and appends those lines. Run it after WriteArchiveAnswers has answered the records."""
import base64
import hashlib
import json
import random

from archive import TARGET
from archive_names import listings, names_changed

SEED = 20261227
FORMAT = "hexagon-decision/1".encode("utf-16-be")
OTHER_FORMAT = "hexagon-decision/2".encode("utf-16-be")
BASE64 = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"


def hash_of(text):
    return hashlib.sha256(text.encode("utf-8")).hexdigest()


def release_id(record):
    return hash_of(record["releaseFile"])


def files_of(record):
    return {f"decisions/{record['evidence']}": record["decision"], f"releases/{release_id(record)}": record["releaseFile"]}


def line(law, group, label, call, record, oracle="java", **fields):
    row = {"law": law, "group": group, "label": label, "oracle": oracle, "call": call,
           "files": fields.pop("files", files_of(record)), "evidence": fields.pop("evidence", record["evidence"])}
    row.update(fields)
    return row


def changed_text(chance, text):
    place = chance.randrange(len(text))
    other = chance.choice([sign for sign in BASE64 if sign != text[place]])
    return text[:place] + other + text[place + 1:]


def changed_bytes(chance, records):
    rows = []
    for index, record in enumerate(chance.sample(records, 150) if len(records) >= 150 else records * 2):
        files = files_of(record)
        path = next(name for name in files if name.startswith("decisions/" if index % 2 else "releases/"))
        files[path] = changed_text(chance, files[path])
        rows.append(line("A4", "changed bytes", f"a changed byte of {path.split('/')[0]}", "read", record,
                         oracle="generator", files=files, **{"class": "read"}))
    return rows[:150]


def rehashed_line(record, label, data, oracle):
    text = base64.b64encode(data).decode("ascii")
    files = files_of(record)
    del files[f"decisions/{record['evidence']}"]
    files[f"decisions/{hash_of(text)}"] = text
    fields = {"class": "read"} if oracle == "generator" else {}
    return line("A4", "rehashed", label, "read", record, oracle=oracle, files=files, evidence=hash_of(text), **fields)


def rehashed(chance, records):
    rows = []
    for record in chance.sample(records, 100):
        data = bytearray(base64.b64decode(record["decision"]))
        kind = len(rows) % 5
        if kind == 0 and FORMAT in data:
            rows.append(rehashed_line(record, "another format", bytes(data).replace(FORMAT, OTHER_FORMAT), "generator"))
        elif kind == 1:
            rows.append(rehashed_line(record, "a trailing byte", bytes(data) + b"\x00", "generator"))
        else:
            place = chance.randrange(1, len(data))
            data[place] = (data[place] + chance.randrange(1, 256)) % 256
            rows.append(rehashed_line(record, f"a byte changed at {place}", bytes(data), "java"))
    return rows


def replays(chance, records):
    rows = []
    for record in records:
        altered = record.get("altered")
        if altered:
            rows.append(line("A6", "replays", f"a replay of a record with a changed {altered}", "replay", record,
                             oracle="generator", **{"class": "replay"}))
            continue
        rows.append(line("A6", "replays", "a replay", "replay", record))
        if chance.random() < 0.5:
            rows.append(line("A6", "replays", "a replay of a trusted release", "replay", record,
                             trusted=[record["release"], "0" * 64]))
        else:
            rows.append(line("A6", "replays", "a replay of an untrusted release", "replay", record,
                             oracle="generator", trusted=["0" * 64], **{"class": "replay"}))
    return rows


def conflicts(chance, records):
    """A record into an archive that holds another text under its name, which it must refuse (A2)."""
    rows = []
    for record in chance.sample(records, 10):
        path = chance.choice([f"decisions/{record['evidence']}", f"releases/{release_id(record)}"])
        row = {key: value for key, value in record.items()
               if key not in ("id", "decision", "releaseFile", "evidence", "runs", "altered", "invalid")}
        rows.append({**row, "law": "A2", "group": "conflicts", "label": f"a record over a changed {path}",
                     "oracle": "generator", "files": {path: "changed"}, "class": "record"})
    return rows


def main():
    chance = random.Random(SEED)
    lines = [json.loads(text) for text in TARGET.read_text(encoding="utf-8").splitlines() if text.strip()]
    records = [row for row in lines if row["call"] == "record" and "files" not in row and "evidence" in row]
    distinct = list({row["evidence"]: row for row in records if row["group"] == "records"}.values())
    added = [line("A3", "round trips", "a read", "read", record) for record in distinct]
    added += changed_bytes(chance, distinct) + names_changed(chance, distinct, line, files_of, release_id)
    added += rehashed(chance, distinct) + listings(chance, distinct, line) + replays(chance, distinct)
    added += conflicts(chance, distinct)
    kept = [row for row in lines if row["call"] == "record" and "files" not in row]
    rows = kept + added
    texts = [json.dumps({"id": f"a{index:04d}", **{key: value for key, value in row.items() if key != "id"}},
                        ensure_ascii=True) for index, row in enumerate(rows)]
    TARGET.write_text("\n".join(texts) + "\n", encoding="utf-8")
    print(len(texts), "lines")


if __name__ == "__main__":
    main()
