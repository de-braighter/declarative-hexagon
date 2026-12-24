"""Write versions.jsonl and the unanswered version-contracts.jsonl of VERSIONS.md. Run from this folder.

The oracle answers every line of versions.jsonl. Java's WriteVersionAnswers answers version-contracts.jsonl and checks
the relations that this generator states."""
import collections
import json
import pathlib
import random

from version_cases import continuity_lines, presentation_lines, run_lines, sensitivity_lines
from version_contracts import contract_and_example_lines
from version_documents import check_example
from version_refusals import base_library, candidate_lines, candidate_refusals, pin_lines, selector_lines, text_not_meaning_lines

SEED = 20261226
FOLDER = pathlib.Path(__file__).resolve().parent.parent
LEAST = {"V1": 400, "V2": 300, "V4": 100, "V5": 40, "V6": 600, "V7": 60}
LEAST_CONTRACTS = 80


def require(condition, message):
    if not condition:
        raise SystemExit(message)


def numbered(lines, prefix):
    return [dict({"id": f"{prefix}{index:04d}"}, **line) for index, line in enumerate(lines)]


def write(name, lines):
    text = "".join(json.dumps(line, ensure_ascii=True) + "\n" for line in lines)
    (FOLDER / name).write_text(text, encoding="ascii")


def main():
    check_example()
    chance = random.Random(SEED)
    lines = presentation_lines(chance, 52) + sensitivity_lines(chance, 110) + continuity_lines(chance, 110)
    for _ in range(2):
        library = base_library(chance)
        lines += pin_lines(chance, library) + selector_lines(chance, library)
    lines += run_lines(chance, 40, 16) + candidate_lines(chance, 64) + candidate_refusals(chance) + text_not_meaning_lines()
    counts = collections.Counter(line["law"] for line in lines)
    for law, least in LEAST.items():
        require(counts[law] >= least, f"{law} holds {counts[law]} lines, fewer than {least}")
    contracts = contract_and_example_lines(chance, 6)
    require(sum(line["law"] == "V3" for line in contracts) >= LEAST_CONTRACTS, "V3 holds too few lines")
    write("versions.jsonl", numbered(lines, "v"))
    write("version-contracts.jsonl", numbered(contracts, "c"))
    answers = collections.Counter(line.get("invalid", "value") for line in lines)
    print(len(lines), "lines", dict(sorted(counts.items())), dict(answers), "and", len(contracts), "contract lines")


if __name__ == "__main__":
    main()
