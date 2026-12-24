"""Write composition-bounds.jsonl: the bound of 1,000 rules that one composition may reach (COMPOSITIONS.md,
amendment 3). Each answer is known by construction: a chain of n rules over `f = 0` gives n - 1, and a tree of
2^d - 1 rules over `f = 1` gives 2^(d - 1). Run from this folder."""
import json
import pathlib

TARGET = pathlib.Path(__file__).resolve().parent.parent / "composition-bounds.jsonl"
COMPOSITION = "c:\n  root: {root}\n  inputs: [f]\n"


def chain(count):
    lines = ["r0:\n  inputs: {f: integer}\n  returns: integer\n  result: f\n"]
    lines += [f"r{index}:\n  inputs: {{r{index - 1}: integer}}\n  returns: integer\n  result: r{index - 1} + 1\n"
              for index in range(1, count)]
    return "".join(lines), f"r{count - 1}"


def tree(depth):
    count = 2 ** depth - 1
    lines = []
    for index in range(count):
        left, right = 2 * index + 1, 2 * index + 2
        if left >= count:
            lines.append(f"t{index}:\n  inputs: {{f: integer}}\n  returns: integer\n  result: f\n")
        else:
            lines.append(f"t{index}:\n  inputs: {{t{left}: integer, t{right}: integer}}\n  returns: integer\n"
                         f"  result: t{left} + t{right}\n")
    return "".join(lines), "t0"


def line(index, label, rules_and_root, facts, answer):
    rules, root = rules_and_root
    return {"id": f"b{index:03d}", "law": "K5", "label": label, "rules": rules,
            "compositions": COMPOSITION.format(root=root), "composition": "c", "facts": facts, **answer}


def number(value):
    return {"expected": {"$number": str(value)}}


COMPILE = {"invalid": "compile"}
CASES = [
    ("a chain of 1,000 rules", chain(1000), {"f": 0}, number(999)),
    ("a chain of 1,001 rules", chain(1001), {"f": 0}, COMPILE),
    ("a chain of 3,000 rules, refused without a crash", chain(3000), {"f": 0}, COMPILE),
    ("a tree of 511 rules", tree(9), {"f": 1}, number(256)),
    ("a tree of 1,023 rules", tree(10), {"f": 1}, COMPILE),
]


def main():
    rows = [line(index, *case) for index, case in enumerate(CASES)]
    TARGET.write_text("".join(json.dumps(row, ensure_ascii=True) + "\n" for row in rows), encoding="ascii")
    print(len(rows), "lines")


if __name__ == "__main__":
    main()
