"""The cases of rules that read a list: whether every value the contract allows is one that the rule takes.

The item's contract changes from case to case; the rule keeps the lines as `Known` declares them. Run it from any
folder: it writes the fixtures below fixtures/fit/ and their entries of cases.json. The answers are written by the
Java build, as README.md says.
"""
import json
from pathlib import Path

HERE = Path(__file__).parent
FIXTURES = HERE / "fixtures" / "fit"
CASES = HERE / "cases.json"
PREFIX = "fit: "

LINE = """type: object
      required: [quantity, unitPrice]
      additionalProperties: false
      properties:
        quantity: { type: integer, minimum: 1 }
        unitPrice: { type: number, minimum: 0 }
        note: { type: [string, "null"], maxLength: 80 }
"""
CONTRACT = """openapi: 3.1.0
info: { title: Offers, version: 1.0.0 }
paths:
  /offers:
    post:
      requestBody: { $ref: "#/components/requestBodies/Offer" }
      responses: { "201": { $ref: "#/components/responses/Offer" } }
  /offers/{id}:
    parameters: [ { name: id, in: path, required: true, schema: { type: string } } ]
    put:
      requestBody: { $ref: "#/components/requestBodies/Offer" }
      responses: { "200": { $ref: "#/components/responses/Offer" } }
components:
  schemas:
    Offer:
      type: object
      required: [id, name, lines, total]
      properties:
        id: { type: string, readOnly: true }
        name: { type: string }
        lines: { type: array, minItems: 1, items: { $ref: "#/components/schemas/Line" } }
        gifts: { type: array, items: { $ref: "#/components/schemas/Line" } }
        total: { type: number, readOnly: true }
        copy: { type: array, readOnly: true, items: { $ref: "#/components/schemas/Line" } }
    Line:
      """ + LINE + """    Known:
      """ + LINE + """    Whole: { type: integer }
    Positive: { type: integer, minimum: 1 }
    Circle: { $ref: "#/components/schemas/Circle" }
    Lines: { type: array, items: { $ref: "#/components/schemas/Known" } }
  requestBodies:
    Offer: { required: true, content: { application/json: { schema: { $ref: "#/components/schemas/Offer" } } } }
  responses:
    Offer: { description: OK, content: { application/json: { schema: { $ref: "#/components/schemas/Offer" } } } }
"""
RULES = """total:
  inputs: { lines: "openapi#/components/schemas/Lines" }
  returns: number
  fold: lines
  seed: 0
  step: acc + item.quantity * item.unitPrice
"""
WEAVE = """openapi: openapi.yaml
rules: ../rules.yaml
resources:
  /offers:
    hooks: { usecase.beforeCreate: total, usecase.beforeUpdate: total }
    ruleBindings:
      total:
        rule: total
        inputs: { lines: proposed.lines }
        store: { total: $ }
        checks:
          - { proposed: { lines: [ { quantity: 3, unitPrice: 0.1 }, { quantity: 1, unitPrice: 0.2, note: null } ] }, allowed: true, outputs: { total: 0.5 } }
"""
QUANTITY = "quantity: { type: integer, minimum: 1 }"
LONG = "quantity: { type: integer, minimum: 1, maximum: 9223372036854775807 }"
PRICE = "unitPrice: { type: number, minimum: 0 }"
NOTE = 'note: { type: [string, "null"], maxLength: 80 }'
ITEMS = 'minItems: 1, items: { $ref: "#/components/schemas/Line" }'


def contract(old, new):
    """The contract with its first occurrence of a text replaced, which lies before `Known`."""
    assert old in CONTRACT, old
    return CONTRACT.replace(old, new, 1), WEAVE


def quantities(line, known):
    """The quantity of the contract, and the one that the rule takes."""
    openapi, text = contract(QUANTITY, line)
    first, second = openapi.split("    Known:")
    assert QUANTITY in second
    return first + "    Known:" + second.replace(QUANTITY, known), text


def weave(old, new):
    assert old in WEAVE, old
    return CONTRACT, WEAVE.replace(old, new, 1)


def cases():
    return [
        ("list", "a rule reads the lines of an item", (CONTRACT, WEAVE)),
        ("example", "an example whose total is wrong", weave("total: 0.5", "total: 0.4")),
        ("example-null", "an example with a null that the rule does not take", weave("unitPrice: 0.1", "unitPrice: null")),
        ("text", "a text for a list", weave("proposed.lines", "proposed.name")),
        ("optional", "a list that may be missing", weave("proposed.lines", "proposed.gifts")),
        ("copy", "a list as an output", (
            contract('copy: { type: array, readOnly: true, items: { $ref: "#/components/schemas/Line" } }',
                     "copy: { type: array, readOnly: true, items: { type: integer } }")[0],
            weave("{ total: $ }", "{ copy: $ }")[1])),
        ("null", "a list that may be null", contract("lines: { type: array", 'lines: { type: [array, "null"]')),
        ("no-items", "a list that says nothing about its entries", contract(ITEMS, "minItems: 1")),
        ("prefix", "a list with entries of their own", contract(ITEMS, ITEMS + ", prefixItems: [ { type: string } ]")),
        ("not-required", "a field that the rule needs may be missing", contract("required: [quantity, unitPrice]", "required: [quantity]")),
        ("none-required", "two fields that the rule needs may be missing", contract("required: [quantity, unitPrice]", "required: []")),
        ("number", "a number for an integer", contract(QUANTITY, "quantity: { type: number, minimum: 1 }")),
        ("integer", "an integer for a number", contract(PRICE, "unitPrice: { type: integer, minimum: 0 }")),
        ("unbounded", "a number without the bound of the rule", contract(PRICE, "unitPrice: { type: number }")),
        ("open", "an object that may hold other fields", contract("additionalProperties: false", "additionalProperties: true")),
        ("pattern", "an object that may hold fields of a pattern", contract("additionalProperties: false", 'additionalProperties: false\n      patternProperties: { "^x": { type: string } }')),
        ("pattern-list", "an object whose patterns are a list", contract("additionalProperties: false", "additionalProperties: false\n      patternProperties: [ 1 ]")),
        ("more", "a field that the rule does not know", contract(PRICE, PRICE + "\n        more: { type: string }")),
        ("less", "a field that the contract does not have", contract("\n        " + NOTE, "")),
        ("inner-null", "a field that may be null", contract(PRICE, 'unitPrice: { type: [number, "null"], minimum: 0 }')),
        ("several", "a field of several types", contract(QUANTITY, "quantity: { type: [integer, string], minimum: 1 }")),
        ("longer", "a longer text than the rule takes", contract(NOTE, 'note: { type: [string, "null"], maxLength: 81 }')),
        ("length-text", "a length written as a text, which limits no request", contract(NOTE, 'note: { type: [string, "null"], maxLength: "80" }')),
        ("length-decimal", "a length written as a decimal, which is whole", contract(NOTE, 'note: { type: [string, "null"], maxLength: 80.0 }')),
        ("length-fraction", "a length with a fraction, which limits no request", contract(NOTE, 'note: { type: [string, "null"], maxLength: 79.5 }')),
        ("long", "the bound of a long on both sides", quantities(*[LONG] * 2)),
        ("long-wider", "a bound that is wider by one than a double can say", quantities(
            "quantity: { type: integer, minimum: 1, maximum: 9007199254740993 }",
            "quantity: { type: integer, minimum: 1, maximum: 9007199254740992 }")),
        ("exclusive", "an integer above an exclusive bound", contract(QUANTITY, "quantity: { type: integer, exclusiveMinimum: 0 }")),
        ("exclusive-low", "an integer above an exclusive bound that is too low", contract(QUANTITY, "quantity: { type: integer, exclusiveMinimum: -1 }")),
        ("exclusive-decimal", "an exclusive bound written as a decimal", contract(QUANTITY, "quantity: { type: integer, exclusiveMinimum: 0.0 }")),
        ("exclusive-number", "a number above an exclusive bound", contract(PRICE, "unitPrice: { type: number, exclusiveMinimum: -1 }")),
        ("ref-own", "a bound beside a reference", contract(QUANTITY, 'quantity: { $ref: "#/components/schemas/Whole", minimum: 1 }')),
        ("ref-wider", "a wider bound beside a reference", contract(QUANTITY, 'quantity: { $ref: "#/components/schemas/Positive", minimum: 0 }')),
        ("ref-circle", "a reference to itself", contract(QUANTITY, 'quantity: { $ref: "#/components/schemas/Circle" }')),
    ]


def main():
    FIXTURES.mkdir(parents=True, exist_ok=True)
    (FIXTURES / "rules.yaml").write_text(RULES, encoding="utf-8")
    entries = []
    for name, label, (openapi, text) in cases():
        folder = FIXTURES / name
        folder.mkdir(exist_ok=True)
        (folder / "openapi.yaml").write_text(openapi, encoding="utf-8")
        (folder / "weave.yaml").write_text(text, encoding="utf-8")
        entries.append({"name": f"{PREFIX}{name}: {label}",
                        "input": {"weave": f"conformance/declarations/fixtures/fit/{name}/weave.yaml"},
                        "answer": f"answers/fit-{name}.json"})
    document = json.loads(CASES.read_text(encoding="utf-8"))
    document["cases"] = [case for case in document["cases"] if not case["name"].startswith(PREFIX)] + entries
    CASES.write_text(json.dumps(document, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
    print(len(entries), "cases of rules that read a list")


if __name__ == "__main__":
    main()
