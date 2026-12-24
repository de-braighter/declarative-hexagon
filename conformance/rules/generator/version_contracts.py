"""The lines of V3 and of the example (VERSIONS.md §4), without answers: Java's VersionedRules writes them.

The generator states each line's relation to the first line of its group: whether each candidate's fingerprint, and
the release, stays the same or differs. The writer of Java's answers refuses a file in which Java breaks one."""
import copy
import json
import pathlib
import re

from version_documents import EXAMPLE, fingerprint

PLAIN = {"inputs": {"day": "integer"}, "returns": "boolean", "result": "day > 0"}
RULES = ("Plain:\n  inputs: {day: integer}\n  returns: boolean\n  result: day > 0\n"
         "Fit:\n  inputs: {terms: \"shop#/components/schemas/Terms\"}\n  returns: boolean\n"
         "  result: terms.months <= 48 and terms.code == '12345'\n"
         "Flagged:\n  inputs: {day: integer}\n  returns: \"shop#/components/schemas/Flag\"\n  result: day > 0\n"
         "Maybe:\n  inputs: {day: integer}\n  returns: \"shop#/components/schemas/MaybeFlag\"\n  result: day > 0\n")
CANDIDATES = ("Plain", "Fit", "Flagged")


ASTRAL = "\U0001F600"
REPLACEMENT = "\ufffd"


def plain_or_quoted(text):
    return text if re.fullmatch(r"[+-]?[0-9][0-9.E+]*|[A-Za-z_][A-Za-z0-9_]*", text) and text not in WORDS else (
        json.dumps(text, ensure_ascii=False))


WORDS = {"true", "false", "null"}


def yaml_of(data):
    """The flow YAML of schema data, every scalar plain where it reads as the same text, else in double quotes."""
    if isinstance(data, str):
        return plain_or_quoted(data)
    if isinstance(data, dict):
        return "{" + ", ".join(f"{json.dumps(key, ensure_ascii=False)}: {yaml_of(value)}"
                               for key, value in data.items()) + "}"
    return "[" + ", ".join(yaml_of(item) for item in data) + "]"


def base_schemas(maximum):
    terms = {"type": "object", "description": "The terms",
             "required": ["months", "pause", REPLACEMENT, ASTRAL],
             "properties": {
                 "months": {"type": "integer", "maximum": str(maximum)},
                 "pause": {"type": ["integer", "null"], "minimum": "0"},
                 "kind": {"type": "string", "enum": ["Low", "High"]},
                 "code": {"type": "string", "minLength": "5"},
                 "labels": {"type": "array", "description": "Labels", "items": {"type": "string"}},
                 "tags": {"type": "array", "items": {"type": "string"}},
                 REPLACEMENT: {"type": "string"}, ASTRAL: {"type": "string"}}}
    return {"Terms": terms, "Month": {"type": "integer", "maximum": str(maximum)},
            "Other": {"type": "string", "description": "Not read"},
            "Flag": {"type": "boolean", "description": "A flag"}, "MaybeFlag": {"type": ["boolean", "null"]}}


def document_of(schemas, block=False):
    if block:
        lines = "".join(f"    {json.dumps(name)}: {yaml_of(schema)}\n" for name, schema in reversed(schemas.items()))
        return "# the same schemas in other orders\nopenapi: 3.1.0\ncomponents:\n  schemas:\n" + lines
    return "openapi: 3.1.0\ncomponents:\n  schemas:\n" + "".join(f"    {json.dumps(name)}: {yaml_of(schema)}\n"
                                                  for name, schema in schemas.items())


def edited(schemas, path, value):
    """A copy of the schemas with the member at the path set to the value, or removed when the value is None."""
    copied = copy.deepcopy(schemas)
    holder = copied
    for name in path[:-1]:
        holder = holder[name]
    if value is None:
        del holder[path[-1]]
    else:
        holder[path[-1]] = value
    return copied


def reordered(schemas, path):
    copied = copy.deepcopy(schemas)
    holder = copied
    for name in path[:-1]:
        holder = holder[name]
    member = holder[path[-1]]
    holder[path[-1]] = dict(reversed(list(member.items()))) if isinstance(member, dict) else list(reversed(member))
    return copied


def variants(maximum):
    """Each variant: its label, its schemas, whether to write them in block style, and its relations to the base.

    A relation the generator does not know is left out; Java's answer then stands, and Node is judged against it."""
    base = base_schemas(maximum)
    terms = ["Terms", "properties"]
    same = {"Plain": "same", "Fit": "same", "Flagged": "same", "release": "same"}
    moved = dict(same, Fit="differs", release="differs")
    data_only = dict(same, release="differs")
    return [
        ("the schemas as drawn", base, False, same),
        ("the components in another order, with a comment", base, True, same),
        ("a description of Terms changed", edited(base, ["Terms", "description"], "Other terms"), False, data_only),
        ("a description of an array changed", edited(base, terms + ["labels", "description"], "Names"), False,
         data_only),
        ("a description added to an array, which is then not streamable",
         edited(base, terms + ["tags", "description"], "Tags"), False, moved),
        ("a maximum written with a point", edited(base, terms + ["months", "maximum"], f"{maximum}.0"), False, moved),
        ("a maximum written with a sign", edited(base, terms + ["months", "maximum"], f"+{maximum}"), False, moved),
        ("a maximum written with an exponent",
         edited(base, terms + ["months", "maximum"], f"{maximum / 10}E1"), False, moved),
        ("a minLength written with a sign and a zero", edited(base, terms + ["code", "minLength"], "+05"), False,
         data_only),
        ("the required names reordered", reordered(base, ["Terms", "required"]), False, data_only),
        ("the labels of an enumeration reordered", reordered(base, terms + ["kind", "enum"]), False, moved),
        ("the properties reordered", reordered(base, terms), False, same),
        ("a nullable kind with null written first", edited(base, terms + ["pause", "type"], ["null", "integer"]), False,
         data_only),
        ("additionalProperties written as true", edited(base, ["Terms", "additionalProperties"], "true"), False,
         data_only),
        ("a format added to an integer", edited(base, terms + ["months", "format"], "int32"), False, data_only),
        ("a reference to an equal schema", edited(base, terms + ["months"], {"$ref": "#/components/schemas/Month"}),
         False, data_only),
        ("a schema that no reference reaches changed", edited(base, ["Other", "description"], "Still not read"),
         False, data_only),
        ("a maximum changed", edited(base, terms + ["months", "maximum"], str(maximum + 1)), False, moved),
        ("a required name dropped", edited(base, ["Terms", "required"], ["months", REPLACEMENT, ASTRAL]), False,
         moved),
        ("a property of another type", edited(base, terms + ["pause", "type"], "number"), False, moved),
        ("a description of Flag changed", edited(base, ["Flag", "description"], "Another flag"), False, data_only),
    ]


def contract_lines(groups):
    lines = []
    pins = {"Plain": fingerprint(PLAIN)}
    for group in range(groups):
        for label, schemas, block, relations in variants(48 + 3 * group):
            documents = {"rules": RULES, "schema:shop": document_of(schemas, block)}
            base = {"law": "V3", "group": f"v3-{group}", "label": label}
            candidates = {name: value for name, value in relations.items() if name != "release"}
            lines.append(dict(base, call="fingerprints", documents=documents, relation=candidates))
            release = {"release": relations["release"]} if "release" in relations else {}
            lines.append(dict(base, call="load", documents=dict(documents, pins=json.dumps(pins) + "\n"),
                              relation=release))
    return lines


def example_lines():
    texts = {name: (EXAMPLE / name).read_text(encoding="utf-8") for name in ("rules.yaml", "openapi.yaml", "pins.json")}
    documents = {"rules": texts["rules.yaml"], "schema:openapi": texts["openapi.yaml"]}
    return [dict(law="H3", call="fingerprints", label="the example's candidates", documents=documents),
            dict(law="H3", call="load", label="the example with its pins",
                 documents=dict(documents, pins=texts["pins.json"]))]


GRID_DAYS = [0, 99, 100, 199, 200, 500]
GRID_MONTHS = [0, 1, 47, 48, 49, 60, 61]
GRID_PAUSES = [-1, 0, 1, 12]


def example_runs(chance, count):
    """The example's two selectors on a grid of facts (S10 of review 1); Java's interpreter writes the answers."""
    texts = {name: (EXAMPLE / name).read_text(encoding="utf-8") for name in ("rules.yaml", "openapi.yaml", "pins.json")}
    documents = {"rules": texts["rules.yaml"], "schema:openapi": texts["openapi.yaml"], "pins": texts["pins.json"]}
    lines = [dict(law="H3", call="run", label="the new agreement on a grid", documents=documents,
                  selector="newAgreement", facts={"pause": pause, "months": months, "day": day})
             for day in GRID_DAYS for months in GRID_MONTHS for pause in GRID_PAUSES]
    for _ in range(count):
        names = ["day", "agreedVersion", "protection", "operation", "previousMonths", "previousPause", "months",
                 "pause"]
        chance.shuffle(names)
        facts = {"day": chance.choice(GRID_DAYS), "agreedVersion": chance.choice(["V1", "V2", "V3"]),
                 "protection": chance.choice(["Term", "Agreement"]), "operation": chance.choice(["Amend", "Renew"]),
                 "previousMonths": chance.choice(GRID_MONTHS), "previousPause": chance.choice(GRID_PAUSES),
                 "months": chance.choice(GRID_MONTHS), "pause": chance.choice(GRID_PAUSES)}
        facts = {name: facts[name] for name in names}
        lines.append(dict(law="H3", call="run", label="the existing agreement on a drawn point of the grid",
                          documents=documents, selector="existingAgreement", facts=facts))
    return lines


def contract_and_example_lines(chance, groups):
    return contract_lines(groups) + example_lines() + example_runs(chance, 180)


if __name__ == "__main__":
    print(len(contract_and_example_lines(__import__('random').Random(1), 6)))
