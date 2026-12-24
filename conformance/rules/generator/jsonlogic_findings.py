"""The cases of the findings of JSONLOGIC.md Amendment 3, from the code review of the port: the library's
`ArrayLike`, and inputs that a pattern or a list read in more than linear time. Java's provider answers them."""
import json
import pathlib

TARGET = pathlib.Path(__file__).resolve().parent.parent / "jsonlogic-findings.jsonl"
SPREAD = {"missing": [["a"]]}
LONG = 100_000
WIDE = 15


def line(label, document, returns, facts=None, inputs=None):
    return {"group": "findings", "law": "J4", "label": label, "oracle": "java",
            "document": json.dumps(document, separators=(",", ":")), "inputs": inputs or {}, "returns": returns,
            "facts": facts or {}}


def array_likes():
    """`missing` on data that is no mapping answers its spread arguments, which equal no list but themselves."""
    some = lambda inner: {"some": [[0], inner]}
    return [
        line("an ArrayLike left of ===", some({"===": [SPREAD, ["a"]]}), "boolean"),
        line("an ArrayLike right of ===", some({"===": [["a"], SPREAD]}), "boolean"),
        line("an ArrayLike left of !==", some({"!==": [SPREAD, ["a"]]}), "boolean"),
        line("an ArrayLike sought by in", some({"in": [SPREAD, [["a"]]]}), "boolean"),
        line("two ArrayLikes kept apart by missing", {"cat": {"missing": [{"map": [[1, 2], SPREAD]}]}}, "string"),
        line("one ArrayLike twice in missing", {"cat": {"some": [[0], {"missing": [SPREAD]}]}}, "string?"),
        line("a list beside an ArrayLike in merge", {"cat": {"merge": [[["a"]], {"map": [[1], SPREAD]}]}}, "string"),
    ]


def wide_missing():
    """`missing` over 2^15 distinct texts, built by reduce, which a hash set reads in linear time."""
    doubled = {"merge": [{"map": [{"var": "accumulator"}, {"cat": [{"var": ""}, side]}]} for side in "ab"]}
    names = {"reduce": [[0] * WIDE, doubled, [""]]}
    return [line(f"missing over 2^{WIDE} distinct names", {"cat": {"substr": [{"cat": {"missing": names}}, 0, 3]}},
                 "string")]


def long_numbers():
    """Texts of many digits that a backtracking pattern reads in quadratic time; they come from the facts too."""
    digits = "1" * LONG + "x"
    return [
        line("a text of 100,000 digits and a letter compared with ==", {"==": [1, {"var": "x"}]}, "boolean",
             {"x": digits}, {"x": "string"}),
        line("a text of 100,000 digits and a letter added", {"+": [1, {"var": "x"}]}, "number?",
             {"x": digits}, {"x": "string"}),
        line("a literal of 80,000 zeros between two ones", None, "number"),
        line("a fraction of 80,000 zeros before a one", None, "number"),
    ]


def main():
    rows = array_likes() + wide_missing() + long_numbers()
    # The two long literals stand as raw text: the document is the text of a number of 80,000 digits.
    rows[-2]["document"] = "1" + "0" * 80_000 + "1"
    rows[-1]["document"] = "0.1" + "0" * 80_000 + "1"
    texts = [json.dumps({"id": f"f{index:03d}", **row}, ensure_ascii=True) for index, row in enumerate(rows)]
    TARGET.write_text("\n".join(texts) + "\n", encoding="utf-8")
    print(len(texts), "finding lines")


if __name__ == "__main__":
    main()
