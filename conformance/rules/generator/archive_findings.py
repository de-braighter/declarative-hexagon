"""The lines of ARCHIVE.md Amendment 3: the findings of the code review of the archive in Node (F10 to F13)."""
import json
import random
import sys
from pathlib import Path

from archive import TARGET
from archive_evidence import entry_of
from archive_files import line, rehashed_line, release_id
from archive_names import identifier
from archive_rehashed import entry_text, rational_bytes, record_bytes, with_member

SEED = 20261228
FINDINGS = Path(__file__).resolve().parent.parent / "archive-findings.jsonl"
# Digits of a numerator and a denominator far beyond the bound, which a read must refuse without reducing them.
CRAFTED_DIGITS = (20_000, 80_000)


def random_digits(chance, count):
    return str(chance.randrange(1, 10)) + "".join(str(chance.randrange(10)) for _ in range(count - 1))


def folder_conflicts(record):
    """F11: a record into an archive whose folder of releases or of decisions is a file refuses at record."""
    row = {key: value for key, value in record.items()
           if key not in ("id", "decision", "releaseFile", "evidence", "runs", "altered", "invalid")}
    return [{**row, "law": "A2", "group": "conflicts", "label": f"a record where {folder} is a file",
             "oracle": "generator", "files": {folder: "a file"}, "class": "record"}
            for folder in ("releases", "decisions")]


def crafted_numbers(chance, record):
    """F13: a rehashed decision whose fact is a rational of many digits refuses at read, within the time of §6."""
    entry = entry_of(record, release_id(record))
    rows = []
    for digits in CRAFTED_DIGITS:
        number = rational_bytes(random_digits(chance, digits), random_digits(chance, digits))
        text = entry_text(with_member(entry, "facts", record_bytes([("f", number)])))
        rows.append(rehashed_line(record, f"a rational of {digits:,} digits over {digits:,}", text))
    return rows


def linked_listings(chance, record):
    """F12: a listing follows a symbolic link to a regular file and leaves out a dangling one (A5)."""
    target, linked, dangling = (identifier(chance) for _ in range(3))
    files = {f"decisions/{target}": "not read", f"decisions/{linked}": {"link": target},
             f"decisions/{dangling}": {"link": "missing"}}
    return [line("A5", "listings", "a folder with a link to a decision and a dangling link", "list", record,
                 oracle="generator", files=files, expected=sorted([target, linked]), **{"class": "value"})]


def main():
    sys.set_int_max_str_digits(0)
    chance = random.Random(SEED)
    lines = [json.loads(text) for text in TARGET.read_text(encoding="utf-8").splitlines() if text.strip()]
    records = [row for row in lines if row["group"] == "records" and "evidence" in row and not row.get("altered")]
    record = chance.choice(records)
    rows = folder_conflicts(record) + crafted_numbers(chance, record) + linked_listings(chance, record)
    texts = [json.dumps({"id": f"f{index:03d}", **row}, ensure_ascii=True) for index, row in enumerate(rows)]
    FINDINGS.write_text("\n".join(texts) + "\n", encoding="utf-8")
    print(len(texts), "finding lines")


if __name__ == "__main__":
    main()
