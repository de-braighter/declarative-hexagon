"""Write the questions of composition-types.jsonl: the type equality of a link, case by case, without answers.

Java's interpreter writes each answer afterwards (`WriteCompositionAnswers`), so Java is the oracle of this file, as
it is of schemas.jsonl. Each case changes one thing of a control that links. Run from this folder.
"""
import json
import pathlib

TARGET = pathlib.Path(__file__).resolve().parent.parent / "composition-types.jsonl"
HEAD = 'openapi: 3.1.0\ninfo: {title: t, version: "1"}\ncomponents:\n  schemas:\n'
INTEGER = "{type: integer}"
SCHEMAS = {
    "Pair": "{type: object, properties: {x: {type: integer}, y: {type: integer}}, required: [x, y], additionalProperties: false}",
    "Swapped": "{type: object, properties: {y: {type: integer}, x: {type: integer}}, required: [x, y], additionalProperties: false}",
    "NumberY": "{type: object, properties: {x: {type: integer}, y: {type: number}}, required: [x, y], additionalProperties: false}",
    "OnlyX": "{type: object, properties: {x: {type: integer}, y: {type: integer}}, required: [x], additionalProperties: false}",
    "Open": "{type: object, properties: {x: {type: integer}, y: {type: integer}}, required: [x, y]}",
    "NullableY": "{type: object, properties: {x: {type: integer}, y: {type: [integer, \"null\"]}}, required: [x, y], additionalProperties: false}",
    "Natural": "{type: integer, minimum: 0}",
    "NaturalPoint": "{type: integer, minimum: 0.0}",
    "Capped": "{type: integer, minimum: 0, maximum: 1000}",
    "Integer": INTEGER,
    "Choice": "{type: string, enum: [A, B]}",
    "Numbers": "{type: array, items: {type: integer}}",
    "Described": "{type: array, description: integers, items: {type: integer}}",
    "Name": "{type: string, minLength: 1}",
}
SCHEMA_TEXT = HEAD + "".join(f"    {name}: {text}\n" for name, text in SCHEMAS.items())
COMPOSITION = "c:\n  root: c\n  inputs: [{inputs}]\n"


def ref(name):
    return f"s#/components/schemas/{name}"


def pair_rules(returned, read):
    return (f"a:\n  inputs: {{f0: integer, f1: integer}}\n  returns: {returned}\n  result: {{x: f0, y: f1}}\n"
            f"c:\n  inputs: {{a: {read}}}\n  result: a.x + a.y\n")


def scalar_rules(returned, read, result="f0 * f0"):
    return (f"a:\n  inputs: {{f0: integer}}\n  returns: {returned}\n  result: {result}\n"
            f"c:\n  inputs: {{a: {read}}}\n  result: a\n")


def choice_rules(returned, read):
    return (f"a:\n  inputs: {{f0: integer}}\n  returns: {returned}\n  result: \"'A' if f0 > 0 else 'B'\"\n"
            f"c:\n  inputs: {{a: {read}}}\n  result: 1 if a == 'A' else 2\n")


def list_rules(returned, read):
    return (f"a:\n  inputs: {{xs: {ref('Numbers')}, f0: integer}}\n  returns: {returned}\n  result: append(xs, f0)\n"
            f"c:\n  inputs: {{a: {read}}}\n  result: a\n")


PAIR = {"f0": 2, "f1": 3}
ONE = {"f0": 4}
LIST = {"xs": [1, 2], "f0": 5}
CASES = [
    ("a record read as its own schema", pair_rules(ref("Pair"), ref("Pair")), PAIR),
    ("a record read with its fields in another order", pair_rules(ref("Pair"), ref("Swapped")), PAIR),
    ("a record read with a field of another type", pair_rules(ref("Pair"), ref("NumberY")), PAIR),
    ("a record read with another required set", pair_rules(ref("Pair"), ref("OnlyX")), PAIR),
    ("a record read as open to more fields", pair_rules(ref("Pair"), ref("Open")), PAIR),
    ("a record read with a nullable field", pair_rules(ref("Pair"), ref("NullableY")), PAIR),
    ("a bound read as the same bound", scalar_rules(ref("Natural"), ref("Natural")), ONE),
    ("a bound read as the same number written 0.0", scalar_rules(ref("Natural"), ref("NaturalPoint")), ONE),
    ("a bound read without it", scalar_rules(ref("Natural"), "integer"), ONE),
    ("a bound read with a maximum more", scalar_rules(ref("Natural"), ref("Capped")), ONE),
    ("an integer of a schema read as integer", scalar_rules(ref("Integer"), "integer"), ONE),
    ("an integer read as an integer of a schema", scalar_rules("integer", ref("Integer")), ONE),
    ("an enumeration read as the same", choice_rules("[A, B]", "[A, B]"), ONE),
    ("an enumeration read with its labels in another order", choice_rules("[A, B]", "[B, A]"), ONE),
    ("an enumeration read as its schema", choice_rules("[A, B]", ref("Choice")), ONE),
    ("an enumeration read as a text", choice_rules("[A, B]", "string"), ONE),
    ("a list read as its schema", list_rules(ref("Numbers"), ref("Numbers")), LIST),
    ("a list read as a schema with a description", list_rules(ref("Numbers"), ref("Described")), LIST),
    ("a text with a least length read as its schema", scalar_rules(ref("Name"), ref("Name"), "\"'ab'\""), {"f0": 1}),
    ("a text with a least length read as a text", scalar_rules(ref("Name"), "string", "\"'ab'\""), {"f0": 1}),
]


def main():
    lines = []
    for index, (label, rules, facts) in enumerate(CASES):
        inputs = ", ".join(facts)
        lines.append(json.dumps({"id": f"t{index:03d}", "law": "K5", "label": label, "rules": rules,
                                 "schemas": {"s": SCHEMA_TEXT}, "compositions": COMPOSITION.format(inputs=inputs),
                                 "composition": "c", "facts": facts}, ensure_ascii=True))
    TARGET.write_text("".join(line + "\n" for line in lines), encoding="ascii")
    print(len(lines), "questions")


if __name__ == "__main__":
    main()
