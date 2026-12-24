"""Writes the record lines of archive.jsonl (ARCHIVE.md §5), with a fixed seed.

Run from this folder: python3 archive.py, then WriteArchiveAnswers, then python3 archive_files.py, then the
writer again. This pass draws the evidence; archive_files.py builds the archives of the other groups."""
import json
import pathlib
import random
import sys

from archive_evidence import files_of
from archive_refusals import edge_records, refused_records

SEED = 20261226
HERE = pathlib.Path(__file__).resolve().parent
TARGET = HERE.parent / "archive.jsonl"
VERSIONS = HERE.parent / "versions.jsonl"
RECORDS = 150
#: Deeper than any value of a line, whose nesting the encoder follows by recursion.
LINE_NESTING = 20_000
REPEATS = 30
KINDS = [{"$number": "1/3"}, {"$number": "-7/2"}, {"$number": "0"}, {"$number": "12345678901234567890"}, True, False,
         None, "", "a", "\u00e9", "\ud83d\ude00", "\ud800", [], [1, "a", None], {"b": 1, "a": [True]}, {"": {}},
         {"$number": "1/1024"}, {"z": {"$number": "-1/3"}, "\u00e9": "x", "e": "y"}]
DESCRIPTIONS = ["integer", "the day of the year", "", "\u00e9t\u00e9", "number?", "a; b"]
PATHS = ["allowed", "version", "release", "facts", "$", "evidence", "facts.day", "missing", "allowed.x", "a..b", ""]


def runs_of_versions():
    rows = [json.loads(line) for line in VERSIONS.read_text(encoding="utf-8").splitlines() if line.strip()]
    return [row for row in rows if row["call"] == "run" and "expected" in row]


def drawn_paths(chance):
    allow = chance.choice([None, None, "allowed", "allowed", chance.choice(PATHS)])
    store = {f"p{index}": chance.choice(PATHS[:7] + ["version", "release"]) for index in range(chance.randrange(4))}
    return allow, store


def record_line(chance, run, label):
    allow, store = drawn_paths(chance)
    inputs = {name: chance.choice(DESCRIPTIONS) for name in run["facts"]}
    return {"law": "A1", "group": "records", "label": label, "oracle": "java", "call": "record",
            "documents": run["documents"], "release": run["expected"]["release"], "selector": run["selector"],
            "facts": run["facts"], "result": run["expected"], "inputs": inputs, "allow": allow, "store": store}


def kind_line(chance, index):
    facts = {f"f{place}": chance.choice(KINDS) for place in range(chance.randrange(5))}
    return {"law": "A1", "group": "records", "label": f"facts and a result of every kind {index}",
            "oracle": "java", "call": "record", "documents": {"rules": "x: 1\n", "pins": "{}"},
            "release": chance.choice(["", "r", "0" * 64]), "selector": chance.choice(["", "s", "\u00e9"]),
            "facts": facts, "result": chance.choice(KINDS), "inputs": {"\ud83d\ude00": "x"}, "allow": None,
            "store": {}}


ALTERED = 20


def altered_line(chance, run, index):
    """The record of a run whose result or release was changed, which a replay must refuse (A6)."""
    row = record_line(chance, run, f"the run {run['id']} with a changed {'result' if index % 2 else 'release'}")
    if index % 2:
        row["result"] = {**run["expected"], "allowed": not run["expected"]["allowed"]}
        row["altered"] = "result"
    else:
        row["release"] = format(chance.getrandbits(256), "064x")
        row["altered"] = "release"
    return row


def records(chance):
    runs = runs_of_versions()
    rows = [record_line(chance, run, f"the run {run['id']}") for run in chance.sample(runs, RECORDS - 30)]
    rows += [kind_line(chance, index) for index in range(30)]
    rows += [altered_line(chance, run, index) for index, run in enumerate(chance.sample(runs, ALTERED))]
    return rows + [order_line(chance, index) for index in range(ORDERS)]


ORDERS = 5
#: Names whose code point order, U+FFFD before U+1F600, is not their UTF-16 order, D83D before FFFD (§2).
ORDER_NAMES = ["\ufffd", "\U0001f600", "\uffff", "z"]


def order_line(chance, index):
    """A record whose every mapping holds names that a sort by code points would write in another order."""
    names = chance.sample(ORDER_NAMES, len(ORDER_NAMES))
    return {"law": "A1", "group": "records", "label": f"names out of code point order {index}", "oracle": "java",
            "call": "record", "documents": {name: "x: 1\n" for name in names}, "release": "r", "selector": "s",
            "facts": {name: chance.choice(KINDS) for name in names}, "result": {name: index for name in names},
            "inputs": {name: name for name in names}, "allow": None, "store": {name: name for name in names}}


def repeats(chance, earlier):
    return [{**row, "law": "A2", "group": "repeats", "label": f"twice: {row['label']}", "runs": 2}
            for row in chance.sample(earlier, REPEATS)]


IDENTITIES = 30


def identities(chance, earlier):
    """`identify` of a recorded evidence answers its identifier, which the generator computes itself (A1)."""
    rows = []
    for row in chance.sample(earlier, IDENTITIES):
        line = {key: value for key, value in row.items() if key not in ("altered",)}
        rows.append({**line, "law": "A1", "group": "identities", "label": f"the identity of {row['label']}",
                     "oracle": "generator", "call": "identify", "expected": files_of(row)[2]})
    return rows


def main():
    sys.set_int_max_str_digits(0)
    sys.setrecursionlimit(LINE_NESTING)
    chance = random.Random(SEED)
    rows = records(chance)
    rows += edge_records(chance, rows)
    rows += repeats(chance, rows) + identities(chance, rows) + refused_records(chance, rows)
    lines = [json.dumps({"id": f"a{index:04d}", **row}, ensure_ascii=True) for index, row in enumerate(rows)]
    TARGET.write_text("\n".join(lines) + "\n", encoding="utf-8")
    print(len(lines), "record lines")


if __name__ == "__main__":
    main()
