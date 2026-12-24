"""Write bounds.jsonl: the cases of BOUNDS.md §4, from seed 20261225, with the oracle's answers.

Run from this folder: `python3 bounds.py`. It prints the sha256 of the file and the counts by bound and answer.
"""
import collections
import hashlib
import pathlib
import platform
import random

import bounds_depth
import bounds_digits
import bounds_templates
from case import line_of

SEED = 20261225
LEAST = {"W1": 100, "W2": 100, "W3": 50}
TARGET = pathlib.Path(__file__).resolve().parent.parent / "bounds.jsonl"

# The groups in the order they draw from the one generator, so the file depends on the seed alone.
GROUPS = [bounds_digits.cases, bounds_depth.cases, bounds_templates.cases]


def require(holds, problem):
    """Stop the generator; unlike assert, this also holds under python3 -O."""
    if not holds:
        raise SystemExit(problem)


def rows_of(chance):
    rows = [row for group in GROUPS for row in group(chance)]
    return [{"id": f"b{index:04d}", **row} for index, row in enumerate(rows)]


def counts_of(rows):
    """Refuse a file that misses the counts of BOUNDS.md §4; answer the counts by bound and answer."""
    by_bound = collections.Counter(row["law"] for row in rows)
    by_answer = collections.Counter(row.get("invalid", "value") for row in rows)
    for bound, least in LEAST.items():
        require(by_bound[bound] >= least, f"{bound} has {by_bound[bound]} cases, fewer than {least}")
    for bound in LEAST:
        answers = {row.get("invalid", "value") for row in rows if row["law"] == bound}
        require("value" in answers and len(answers) > 1, f"{bound} lacks a value or an invalid case")
    return by_bound, by_answer


def main():
    rows = rows_of(random.Random(SEED))
    by_bound, by_answer = counts_of(rows)
    text = "".join(line_of(row) + "\n" for row in rows)
    TARGET.write_text(text, encoding="utf-8", newline="\n")
    print("python", platform.python_version())
    print("sha256", hashlib.sha256(text.encode("utf-8")).hexdigest())
    print("answers", dict(by_answer))
    print("bounds", dict(by_bound))


if __name__ == "__main__":
    main()
