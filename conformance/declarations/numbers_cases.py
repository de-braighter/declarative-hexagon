"""The cases of the consecutive numbers of an item: their forms, their rows, and what does not fit.

Run it from any folder: it writes the fixtures below fixtures/numbers/ and their entries of cases.json. The answers
are written by the Java build, as README.md says.
"""
import json
from pathlib import Path

HERE = Path(__file__).parent
FIXTURES = HERE / "fixtures" / "numbers"
CASES = HERE / "cases.json"
PREFIX = "numbers: "


def contract(required="id, status, amount"):
    item = 'content: { application/json: { schema: { $ref: "#/components/schemas/Bill" } } }'
    body = "requestBody: { required: true, content: { application/json: { schema: { type: object, required: [label], properties: { label: { type: string } } } } } }, "
    return f"""openapi: 3.1.0
info: {{ title: Numbers, version: 1.0.0 }}
paths:
  /bills:
    post: {{ requestBody: {{ required: true, {item} }}, responses: {{ "201": {{ description: Made, {item} }} }} }}
  /bills/{{id}}/send:
    parameters: [ {{ name: id, in: path, required: true, schema: {{ type: string }} }} ]
    post: {{ {body}responses: {{ "200": {{ description: OK, {item} }} }} }}
components:
  schemas:
    Bill:
      type: object
      required: [{required}]
      properties:
        id: {{ type: string, readOnly: true }}
        number: {{ type: string, readOnly: true }}
        entry: {{ type: integer, readOnly: true }}
        bills: {{ type: integer, readOnly: true }}
        label: {{ type: string, readOnly: true }}
        issued: {{ type: string, format: date }}
        note: {{ type: string }}
        amount: {{ type: number }}
        status: {{ type: string, readOnly: true, enum: [draft, sent], default: draft }}
"""


RULES = """twice: { inputs: { amount: number }, returns: number, result: amount * 2 }
named: { inputs: { amount: number }, returns: string, result: "'a'" }
"""


def weave(numbers, more="", state="    state: status\n    actions: { send: { from: draft, to: sent, set: { label: label } } }\n"):
    return f"""openapi: openapi.yaml
rules: rules.yaml
resources:
  /bills:
    numbers: {numbers}
{state}{more}"""


ALL = [
    ("whole", "a whole number from the first item on", weave("{ entry: {} }")),
    ("text", "a text with digits at least, a year, two states and a start, and a whole number beside it",
     weave('{ number: { form: "R-{year}-{number:4}", date: issued, in: [sent, draft], start: 100 }, entry: { in: sent } }')),
    ("year-last", "a form with the year behind the number", weave('{ number: { form: "{number}/{year}", date: issued } }')),
    ("required", "a required number that each item has at once", weave('{ number: { form: "{number}", in: draft } }'), contract("id, number")),
    ("required-later", "a required number that a new item has not", weave('{ number: { form: "{number}", in: sent } }'), contract("id, number")),
    ("missing", "a property that the contract lacks", weave("{ count: {} }")),
    ("id", "the id of the item", weave('{ id: { form: "{number}" } }')),
    ("writable", "a property that a caller can write", weave('{ note: { form: "{number}" } }')),
    ("no-form", "a text without a form", weave("{ number: {} }")),
    ("form-of-whole", "a whole number with a form", weave('{ entry: { form: "{number}" } }')),
    ("own", "a store of the application", weave("{ entry: {} }", "    driven: own\n")),
    ("no-date", "a year without a date", weave('{ number: { form: "{year}-{number}" } }')),
    ("no-year", "a date without a year", weave('{ number: { form: "{number}", date: issued } }')),
    ("date-of-whole", "a date for a whole number", weave("{ entry: { date: issued } }")),
    ("no-such-date", "a date that the contract lacks", weave('{ number: { form: "{year}-{number}", date: due } }')),
    ("text-for-date", "a date that is any text", weave('{ number: { form: "{year}-{number}", date: note } }')),
    ("no-state", "a state where the item has none", weave("{ entry: { in: sent } }", state=""), ),
    ("state", "a state that the contract lacks", weave("{ entry: { in: [sent, paid] } }")),
    ("total", "a total too", weave("{ bills: {} }", "    totals: { bills: { count: /bills } }\n")),
    ("set", "an action that would write it", weave('{ label: { form: "{number}" } }')),
    ("rule", "a rule that would write it", weave('{ number: { form: "{number}" } }', """    hooks: { usecase.beforeCreate: named }
    ruleBindings: { named: { rule: named, inputs: { amount: proposed.amount }, store: { number: $ } } }
""")),
    ("several", "every number that does not fit, in the order of the file", weave("{ count: {}, number: {} }")),
    ("two-places", "a form with two numbers", weave('{ number: { form: "{number}-{number}" } }')),
    ("no-place", "a form without a number", weave('{ number: { form: "R-{year}", date: issued } }')),
    ("two-years", "a form with two years", weave('{ number: { form: "{year}{number}{year}", date: issued } }')),
    ("start", "a start below one", weave("{ entry: { start: 0 } }")),
]


def main():
    cases = json.loads(CASES.read_text(encoding="utf-8"))
    kept = [case for case in cases["cases"] if not case["name"].startswith(PREFIX)]
    for name, what, text, *api in ALL:
        folder = FIXTURES / name
        folder.mkdir(parents=True, exist_ok=True)
        (folder / "openapi.yaml").write_text(api[0] if api else contract(), encoding="utf-8")
        (folder / "rules.yaml").write_text(RULES, encoding="utf-8")
        (folder / "weave.yaml").write_text(text, encoding="utf-8")
        kept.append({
            "name": f"{PREFIX}{name}: {what}",
            "input": {"weave": f"conformance/declarations/fixtures/numbers/{name}/weave.yaml"},
            "answer": f"answers/numbers-{name}.json",
        })
    cases["cases"] = kept
    CASES.write_text(json.dumps(cases, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")


main()
