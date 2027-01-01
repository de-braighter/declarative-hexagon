"""The cases of the actions that are due by themselves: when they are, and what does not fit.

Run it from any folder: it writes the fixtures below fixtures/due/ and their entries of cases.json. The answers
are written by the Java build, as README.md says.
"""
import json
from pathlib import Path

HERE = Path(__file__).parent
FIXTURES = HERE / "fixtures" / "due"
CASES = HERE / "cases.json"
PREFIX = "due: "


def contract(required="false"):
    item = 'content: { application/json: { schema: { $ref: "#/components/schemas/Bill" } } }'
    answers = f'responses: {{ "200": {{ description: OK, {item} }} }}'
    body = f"requestBody: {{ required: {required}, content: {{ application/json: {{ schema: {{ type: object, properties: {{ label: {{ type: string }} }} }} }} }} }}, "
    place = "    parameters: [ { name: id, in: path, required: true, schema: { type: string } } ]"
    return f"""openapi: 3.1.0
info: {{ title: Due, version: 1.0.0 }}
paths:
  /bills:
    post: {{ requestBody: {{ required: true, {item} }}, responses: {{ "201": {{ description: Made, {item} }} }} }}
  /bills/{{id}}/remind:
{place}
    post: {{ {body}{answers} }}
  /bills/{{id}}/warn:
{place}
    post: {{ {answers} }}
components:
  schemas:
    Bill:
      type: object
      required: [id, status]
      properties:
        id: {{ type: string, readOnly: true }}
        label: {{ type: string, readOnly: true }}
        issued: {{ type: string, format: date }}
        made: {{ type: string, format: date-time }}
        note: {{ type: string }}
        bills: {{ type: integer, readOnly: true }}
        status: {{ type: string, readOnly: true, enum: [sent, reminded, warned], default: sent }}
"""


RULES = """twice: { inputs: { amount: number }, returns: number, result: amount * 2 }
"""


def weave(remind, warn="", to="reminded", back="warned", more=""):
    return f"""openapi: openapi.yaml
rules: rules.yaml
resources:
  /bills:
    state: status
    actions:
      remind: {{ from: sent, to: {to}, set: {{ label: label }}{remind and ", due: " + remind} }}
      warn: {{ from: [sent, reminded], to: {back}{warn and ", due: " + warn} }}
{more}"""


AFTER = "{ days: 30, after: issued }"
ALL = [
    ("after", "days after a date, and a later action that waits for the earlier one", weave(AFTER, "{ days: 60, after: issued }")),
    ("before", "a day before a date", weave("{ days: 1, before: issued }")),
    ("on", "the date itself", weave("{ on: issued }")),
    ("missing", "a date that the contract lacks", weave("{ on: paid }")),
    ("text", "a date that is any text", weave("{ on: note }")),
    ("moment", "a moment in place of a date", weave("{ on: made }")),
    ("total", "a total in place of a date", weave("{ on: bills }", more="    totals: { bills: { count: /bills } }\n")),
    ("input", "an action that needs an input", weave(AFTER), contract("true")),
    ("itself", "an action that leads back to where it begins", weave(AFTER, AFTER, back="reminded")),
    ("circle", "two actions that lead to each other", weave(AFTER, AFTER, back="sent")),
    ("by-hand", "a way back that a person has to go", weave(AFTER, back="sent")),
    ("own", "a store of the application", weave(AFTER, more="    driven: own\n")),
    ("no-day", "no days at all after a date", weave("{ days: 0, after: issued }")),
    ("no-days", "a date after which nothing says when", weave("{ after: issued }")),
    ("days-on", "days on a date", weave("{ days: 1, on: issued }")),
    ("two-dates", "two dates", weave("{ days: 1, after: issued, before: issued }")),
    ("nothing", "nothing that says when", weave("{}")),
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
            "input": {"weave": f"conformance/declarations/fixtures/due/{name}/weave.yaml"},
            "answer": f"answers/due-{name}.json",
        })
    cases["cases"] = kept
    CASES.write_text(json.dumps(cases, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")


main()
