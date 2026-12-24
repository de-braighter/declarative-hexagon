"""Writes jsonlogic.jsonl, the cases of JSONLOGIC.md §4, with a fixed seed.

Run from this folder: python3 jsonlogic.py. WriteJsonLogicAnswers must run after it, since Java's provider
writes the answers of the lines whose oracle is `java`, and checks every other line's answer."""
import hashlib
import pathlib
import random

import jsonlogic_draws as draws
import jsonlogic_loads as loads
import jsonlogic_numbers as numbers
import jsonlogic_values as values
from jsonlogic_lines import text_of
from jsonlogic_places import first_places
from jsonlogic_places_more import more_places

SEED = 20261224
TARGET = pathlib.Path(__file__).resolve().parent.parent / "jsonlogic.jsonl"
LEAST = {"contracts": 40, "grammar": 300, "nesting": 40, "operators": 200, "counts": 200, "numbers": 300,
         "facts": 300, "places": 200, "operations": 1500, "compositions": 800, "repeats": 50}
PLACES_PER_STATEMENT = 10
STATEMENTS = [f"Q{number}" for number in range(4, 21)]


def drawn_groups(chance):
    groups = {"contracts": values.contracts(chance), "grammar": loads.grammar(chance),
              "nesting": values.nesting(chance), "operators": loads.operators(chance),
              "counts": loads.counts(chance), "numbers": numbers.numbers(chance), "facts": numbers.facts(chance),
              "places": first_places() + more_places(), "operations": draws.operations(chance),
              "compositions": draws.compositions(chance)}
    groups["repeats"] = draws.repeats(chance, groups["operations"] + groups["compositions"])
    return groups


def require_counts(groups):
    for group, least in LEAST.items():
        if len(groups[group]) < least:
            raise SystemExit(f"group {group} holds {len(groups[group])} lines, fewer than {least}")
    laws = [row["law"] for row in groups["places"]]
    for statement in STATEMENTS:
        if laws.count(statement) < PLACES_PER_STATEMENT:
            raise SystemExit(f"places hold {laws.count(statement)} lines of {statement}")
    operators = [row["document"] for row in groups["operations"]]
    for name in draws.DRAWN_OPERATORS:
        if sum(f'{{"{name}":' in document for document in operators) < 30:
            raise SystemExit(f"operations hold fewer than 30 lines of {name}")


def main():
    groups = drawn_groups(random.Random(SEED))
    require_counts(groups)
    lines = []
    for group, rows in groups.items():
        for row in rows:
            lines.append(text_of({"group": group, **{key: value for key, value in row.items() if key != "group"}},
                                 len(lines)))
    text = "\n".join(lines) + "\n"
    TARGET.write_text(text, encoding="utf-8")
    print(len(lines), "lines")
    print("sha256", hashlib.sha256(text.encode("utf-8")).hexdigest())


if __name__ == "__main__":
    main()
