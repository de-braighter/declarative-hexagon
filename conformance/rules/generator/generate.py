"""Write generated.jsonl: the 5,000 cases of LAWS.md §4, drawn from seed 20261224, with the oracle's answers.

Run from this folder: `python3 generate.py`. It prints the sha256 of the file and the counts by law and answer.
"""
import collections
import hashlib
import pathlib
import platform
import random

import compile_cases
import logic_cases
import numbers_cases
import rules_cases
from case import line_of

SEED = 20261224
TOTAL = 5000
LEAST_PER_LAW = 100
LAWS = 16
LEAST_BOUNDS = 50
LEAST_PER_ANSWER = 1000
TARGET = pathlib.Path(__file__).resolve().parent.parent / "generated.jsonl"

# The groups in the order they draw from the one generator, so the file depends on the seed alone.
GROUPS = [
    numbers_cases.arithmetic, numbers_cases.field_laws, numbers_cases.division, numbers_cases.power_limits,
    numbers_cases.power_precedence, numbers_cases.rounding,
    logic_cases.trichotomy, logic_cases.refused_comparisons, logic_cases.laziness, logic_cases.texts,
    logic_cases.field_order,
    rules_cases.derivations, rules_cases.guards, rules_cases.folds, rules_cases.input_contracts,
    rules_cases.return_contracts,
    compile_cases.refused_documents, compile_cases.reading_facts, compile_cases.digit_bounds,
]


def rows_of(chance):
    """Every case of every group, each labelled with its place in the file."""
    rows = [row for group in GROUPS for row in group(chance)]
    return [{"id": f"g{index:04d}", **row} for index, row in enumerate(rows)]


def require_counts(rows):
    """Refuse a file that misses the counts LAWS.md §4 fixes; answer the counts by law and by answer."""
    by_law = collections.Counter(row["law"] for row in rows)
    by_answer = collections.Counter("invalid" if "invalid" in row else "value" for row in rows)
    laws = {law: count for law, count in by_law.items() if law.startswith("L")}
    require(len(rows) == TOTAL, f"{len(rows)} cases, not {TOTAL}")
    require(len(laws) == LAWS and min(laws.values()) >= LEAST_PER_LAW, f"a law has fewer than {LEAST_PER_LAW}: {by_law}")
    require(by_law["bounds"] >= LEAST_BOUNDS, f"the bound has fewer than {LEAST_BOUNDS} cases")
    require(min(by_answer.values()) >= LEAST_PER_ANSWER, f"an answer has fewer than {LEAST_PER_ANSWER}: {by_answer}")
    return by_law, by_answer


def require(holds, problem):
    """Stop the generator; unlike assert, this also holds under python3 -O (review 2, N2)."""
    if not holds:
        raise SystemExit(problem)


def main():
    rows = rows_of(random.Random(SEED))
    by_law, by_answer = require_counts(rows)
    text = "".join(line_of(row) + "\n" for row in rows)
    TARGET.write_text(text, encoding="utf-8", newline="\n")
    print("python", platform.python_version())
    print("sha256", hashlib.sha256(text.encode("utf-8")).hexdigest())
    print("answers", dict(by_answer))
    for law in sorted(by_law, key=lambda name: (not name.startswith("L"), int(name[1:]) if name.startswith("L") else 0)):
        print(law, by_law[law])


if __name__ == "__main__":
    main()
