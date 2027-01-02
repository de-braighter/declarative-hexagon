"""The cases of the properties that not everybody sees: who sees them, and what does not fit.

Run it from any folder: it writes the fixtures below fixtures/seen/ and their entries of cases.json. The answers
are written by the Java build, as README.md says.
"""
import json
from pathlib import Path

HERE = Path(__file__).parent
FIXTURES = HERE / "fixtures" / "seen"
CASES = HERE / "cases.json"
PREFIX = "seen: "
CLOSED = "security: [ { signIn: [] } ]\n"


def contract(security=CLOSED, read=""):
    item = 'content: { application/json: { schema: { $ref: "#/components/schemas/Hour" } } }'
    items = 'content: { application/json: { schema: { type: array, items: { $ref: "#/components/schemas/Hour" } } } }'
    place = "    parameters: [ { name: id, in: path, required: true, schema: { type: string } } ]"
    return f"""openapi: 3.1.0
info: {{ title: Seen, version: 1.0.0 }}
{security}paths:
  /hours:
    get: {{ {read}responses: {{ "200": {{ description: OK, {items} }} }} }}
    post: {{ requestBody: {{ required: true, {item} }}, responses: {{ "201": {{ description: Made, {item} }} }} }}
  /hours/{{id}}:
{place}
    get: {{ {read}responses: {{ "200": {{ description: OK, {item} }} }} }}
  /hours/{{id}}/close:
{place}
    post: {{ responses: {{ "200": {{ description: OK, {item} }} }} }}
components:
  securitySchemes:
    signIn: {{ type: http, scheme: bearer }}
  schemas:
    Hour:
      type: object
      required: [id, status, amount]
      properties:
        id: {{ type: string, readOnly: true }}
        workerId: {{ type: string, readOnly: true }}
        worker: {{ type: string, readOnly: true }}
        entry: {{ type: string, readOnly: true }}
        label: {{ type: string, readOnly: true }}
        hours: {{ type: integer, readOnly: true }}
        assignee: {{ type: string }}
        amount: {{ type: number }}
        status: {{ type: string, readOnly: true, enum: [open, closed], default: open }}
"""


RULES = """named: { inputs: { amount: number }, returns: string, result: "'a'" }
"""


def weave(seen, more=""):
    return f"""openapi: openapi.yaml
rules: rules.yaml
resources:
  /hours:
    seen: {seen}
    state: status
    actions: {{ close: {{ from: open, to: closed }} }}
{more}"""


ALL = [
    ("roles", "one role, several, and whoever is signed in",
     weave("{ hours: true, label: LEAD, assignee: [LEAD, BOSS] }")),
    ("total", "a total and the owner that only a lead sees",
     weave("{ hours: LEAD, workerId: LEAD }", "    totals: { hours: { count: /hours } }\n    own: { by: workerId, all: true }\n")),
    ("missing", "a property that the contract lacks", weave("{ price: LEAD }")),
    ("id", "the id of the item", weave("{ id: LEAD }")),
    ("state", "the state", weave("{ status: LEAD }")),
    ("required", "a property that every item has", weave("{ amount: LEAD }")),
    ("store", "a store of the application", weave("{ label: LEAD }", "    driven: own\n")),
    ("open", "a contract without a sign-in", weave("{ label: LEAD }"), contract("")),
    ("no-roles", "an empty list of roles", weave("{ label: [] }")),
    ("nobody", "a word that is neither a role nor true", weave("{ label: false }")),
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
            "input": {"weave": f"conformance/declarations/fixtures/seen/{name}/weave.yaml"},
            "answer": f"answers/seen-{name}.json",
        })
    cases["cases"] = kept
    CASES.write_text(json.dumps(cases, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")


main()
