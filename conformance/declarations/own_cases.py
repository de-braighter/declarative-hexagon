"""The cases of the items that only their owner sees: who the owner is, who sees all, and what does not fit.

Run it from any folder: it writes the fixtures below fixtures/own/ and their entries of cases.json. The answers
are written by the Java build, as README.md says.
"""
import json
from pathlib import Path

HERE = Path(__file__).parent
FIXTURES = HERE / "fixtures" / "own"
CASES = HERE / "cases.json"
PREFIX = "own: "
CLOSED = "security: [ { signIn: [] } ]\n"


def contract(security=CLOSED, read=""):
    item = 'content: { application/json: { schema: { $ref: "#/components/schemas/Hour" } } }'
    items = 'content: { application/json: { schema: { type: array, items: { $ref: "#/components/schemas/Hour" } } } }'
    place = "    parameters: [ { name: id, in: path, required: true, schema: { type: string } } ]"
    return f"""openapi: 3.1.0
info: {{ title: Own, version: 1.0.0 }}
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


def weave(own, more=""):
    return f"""openapi: openapi.yaml
rules: rules.yaml
resources:
  /hours:
    own: {own}
    state: status
    actions: {{ close: {{ from: open, to: closed }} }}
{more}"""


ALL = [
    ("maker", "whoever made the item", weave("{ by: workerId }")),
    ("named", "whoever made the item, with the name, and two roles that see all",
     weave("{ by: workerId, name: worker, all: [LEAD, BOSS] }")),
    ("assigned", "whoever the item is assigned to, and one role that sees all", weave("{ by: assignee, all: LEAD }")),
    ("everybody", "whoever made the item, and whoever is signed in sees all", weave("{ by: workerId, all: true }")),
    ("missing", "a property that the contract lacks", weave("{ by: owner }")),
    ("id", "the id of the item", weave("{ by: id }")),
    ("number", "a property that is no text", weave("{ by: amount }")),
    ("state", "the state", weave("{ by: status }")),
    ("total", "a total", weave("{ by: hours }", "    totals: { hours: { count: /hours } }\n")),
    ("consecutive", "a consecutive number", weave("{ by: entry }", '    numbers: { entry: { form: "{number}" } }\n')),
    ("rule", "a property that a rule writes", weave("{ by: label }", """    hooks: { usecase.beforeCreate: named }
    ruleBindings: { named: { rule: named, inputs: { amount: proposed.amount }, store: { label: $ } } }
""")),
    ("same-name", "one property for the id and the name", weave("{ by: workerId, name: workerId }")),
    ("no-such-name", "a name that the contract lacks", weave("{ by: workerId, name: who }")),
    ("writable-name", "a name that a caller can write", weave("{ by: workerId, name: assignee }")),
    ("assigned-name", "a name beside an owner that a caller can write", weave("{ by: assignee, name: worker }")),
    ("store", "a store of the application", weave("{ by: workerId }", "    driven: own\n")),
    ("open", "a contract without a sign-in", weave("{ by: workerId }"), contract("")),
    ("open-read", "calls that everybody may do", weave("{ by: workerId }"), contract(read="security: [], ")),
    ("no-by", "no owner", weave("{ all: LEAD }")),
    ("no-roles", "an empty list of roles", weave("{ by: workerId, all: [] }")),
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
            "input": {"weave": f"conformance/declarations/fixtures/own/{name}/weave.yaml"},
            "answer": f"answers/own-{name}.json",
        })
    cases["cases"] = kept
    CASES.write_text(json.dumps(cases, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")


main()
