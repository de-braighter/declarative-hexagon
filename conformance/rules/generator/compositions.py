"""Write compositions.jsonl: the cases of COMPOSITIONS.md §4, drawn from seed 20261225, with the oracle's answers.

Run from this folder: `python3 compositions.py`. It prints the sha256 of the file and the counts by law and answer.
"""
import collections
import hashlib
import json
import pathlib
import platform
import random

import composition_cases
import composition_refusals

SEED = 20261225
TARGET = pathlib.Path(__file__).resolve().parent.parent / "compositions.jsonl"
GROUPS = [
    composition_cases.substitution, composition_cases.inlining, composition_cases.sharing,
    composition_cases.order, composition_refusals.linking, composition_refusals.reading_facts,
    composition_cases.eagerness,
]
LEAST = {"K1": 700, "K2": 300, "K3": 200, "K4": 600, "K5": 288, "K6": 106, "K7": 150}
LEAST_PER_ANSWER = 140


def rows_of(chance):
    rows = [row for group in GROUPS for row in group(chance)]
    return [{"id": f"k{index:04d}", **row} for index, row in enumerate(rows)]


def answer_kind(row):
    return "value" if "expected" in row else "invalid at " + row["invalid"]


def require(condition, message):
    """A check that `python3 -O` keeps, unlike `assert`."""
    if not condition:
        raise SystemExit("refused: " + message)


def require_counts(rows):
    by_law = collections.Counter(row["law"] for row in rows)
    for law, least in LEAST.items():
        require(by_law[law] >= least, f"{law} has {by_law[law]} lines")
    by_answer = collections.Counter(answer_kind(row) for row in rows)
    for kind in ("value", "invalid at compile", "invalid at evaluate"):
        require(by_answer[kind] >= LEAST_PER_ANSWER, f"{kind} has {by_answer[kind]} lines")
    return by_law, by_answer


def main():
    rows = rows_of(random.Random(SEED))
    by_law, by_answer = require_counts(rows)
    text = "".join(json.dumps(row, ensure_ascii=True) + "\n" for row in rows)
    TARGET.write_text(text, encoding="ascii")
    print("python", platform.python_version())
    print("sha256", hashlib.sha256(text.encode("ascii")).hexdigest())
    print("lines", len(rows), dict(sorted(by_law.items())), dict(sorted(by_answer.items())))


if __name__ == "__main__":
    main()
