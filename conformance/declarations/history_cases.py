"""The cases of the histories: whose changes the items of a resource tell of, and what does not fit.

Run it from any folder: it writes the fixtures below fixtures/history/ and their entries of cases.json. The answers
are written by the Java build, as README.md says.
"""
import json
from pathlib import Path

HERE = Path(__file__).parent
FIXTURES = HERE / "fixtures" / "history"
CASES = HERE / "cases.json"
PREFIX = "history: "
PLACE = "    parameters: [ { name: id, in: path, required: true, schema: { type: string } } ]"
ENTRY = {
    "bill": "{ type: string }",
    "at": "{ type: string, format: date-time }",
    "what": "{ type: string }",
    "workerId": "{ type: string }",
    "worker": "{ type: string }",
    "changed": "{ type: array, items: { type: string } }",
    "status": "{ type: string }",
    "amount": "{ type: number }",
}


def content(name, listed=False):
    schema = f'{{ $ref: "#/components/schemas/{name}" }}'
    schema = f"{{ type: array, items: {schema} }}" if listed else schema
    return f"content: {{ application/json: {{ schema: {schema} }} }}"


def contract(entry=None, required="bill", more="", tag="", secret=""):
    properties = "".join(f"\n        {name}: {schema}" for name, schema in {**ENTRY, **(entry or {})}.items() if schema)
    return f"""openapi: 3.1.0
info: {{ title: History, version: 1.0.0 }}
security: [ {{ signIn: [] }} ]
paths:
  /bills:
    get: {{ responses: {{ "200": {{ description: OK, {content("Bill", True)} }} }} }}
    post: {{ requestBody: {{ required: true, {content("Bill")} }}, responses: {{ "201": {{ description: Made, {content("Bill")} }} }} }}
  /bills/{{id}}:
{PLACE}
    get: {{ responses: {{ "200": {{ description: OK, {content("Bill")} }} }} }}
  /bill-changes:
    get: {{ responses: {{ "200": {{ description: OK, {content("Change", True)} }} }} }}
{more}  /bill-changes/{{id}}:
{PLACE}
    get: {{ responses: {{ "200": {{ description: OK, {tag}{content("Change")} }} }} }}
components:
  securitySchemes:
    signIn: {{ type: http, scheme: bearer }}
  schemas:
    Bill:
      type: object
      required: [id, status]
      properties:
        id: {{ type: string, readOnly: true }}
        writer: {{ type: string, readOnly: true }}
        note: {{ type: string{secret} }}
        amount: {{ type: number }}
        status: {{ type: string }}
        changes: {{ type: integer, readOnly: true }}
    Change:
      type: object
      required: [id, {required}]
      properties:
        id: {{ type: string, readOnly: true }}{properties}
"""


WORDS = "{ of: /bills, item: bill, at: at, what: what, by: workerId, name: worker, changed: changed, values: [status, amount] }"


def weave(history=WORDS, more="", bills=""):
    return f"""openapi: openapi.yaml
resources:
  /bills: {{ {bills} }}
  /bill-changes:
    history: {history}
{more}"""


POST = f'    post: {{ requestBody: {{ required: true, {content("Change")} }}, responses: {{ "201": {{ description: Made, {content("Change")} }} }} }}\n'
TAG = "headers: { ETag: { schema: { type: string } } }, "
FEW = {name: "" for name in ENTRY if name != "bill"}

ALL = [
    ("all", "every word", weave()),
    ("few", "the item alone", weave("{ of: /bills, item: bill }"), contract(FEW)),
    ("table", "a table and columns of its own", weave(more="    table: changes_of_bills\n    columns: { at: changed_at }\n")),
    ("missing", "properties that the contract lacks",
     weave(WORDS.replace("at: at", "at: when").replace("amount", "price"))),
    ("types", "properties of another type", weave(),
     contract({"bill": "{ type: integer }", "at": "{ type: string }", "changed": "{ type: string }", "amount": "{ type: string }"})),
    ("id", "the id of the entry", weave(WORDS.replace("item: bill", "item: id").replace("[status", "[id, status"))),
    ("twice", "a property named twice, and one that nothing fills", weave(WORDS.replace("name: worker", "name: workerId"))),
    ("required", "what an entry can lack, but the contract requires", weave(), contract(required="bill, workerId, worker, amount, status")),
    ("source", "another resource that is not there", weave(WORDS.replace("/bills", "/offers"))),
    ("source-store", "another resource with a store of the application", weave(bills="driven: own")),
    ("source-lacks", "values that the item does not store", weave(WORDS.replace("[status, amount]", "[status, amount, changes, colour]"), bills="totals: { changes: { count: /bill-changes } }"),
     contract({"changes": "{ type: integer }", "colour": "{ type: string }"})),
    ("write-only", "a value that nobody reads", weave(WORDS.replace("[status", "[note, status")),
     contract({"note": "{ type: string }"}, secret=", writeOnly: true")),
    ("itself", "its own changes", weave(WORDS.replace("/bills", "/bill-changes"))),
    ("written", "a contract that lets people write entries", weave(), contract(more=POST)),
    ("tag", "an ETag", weave(), contract(tag=TAG)),
    ("store", "a store of the application", weave(more="    driven: own\n")),
    ("beside", "words that have no effect",
     weave(more="    state: what\n    references: { bill: /bills }\n    totals: { amount: { sum: amount, of: /bills } }\n")),
    ("seen", "a value that not everybody sees", weave(bills="seen: { amount: LEAD }")),
    ("seen-too", "a value that not everybody sees in the entries either",
     weave(bills="seen: { amount: LEAD }", more="    seen: { amount: [LEAD, OFFICE] }\n")),
    ("own", "items that not everybody sees", weave(bills="own: { by: writer }")),
    ("own-too", "entries that not everybody sees either", weave(bills="own: { by: writer }", more="    own: { by: workerId }\n")),
    ("own-all", "items that belong to somebody and that everybody sees", weave(bills="own: { by: writer, all: true }")),
    ("no-item", "a history that does not say of which item", weave("{ of: /bills, at: at }")),
]


def main():
    cases = json.loads(CASES.read_text(encoding="utf-8"))
    kept = [case for case in cases["cases"] if not case["name"].startswith(PREFIX)]
    for name, what, text, *api in ALL:
        folder = FIXTURES / name
        folder.mkdir(parents=True, exist_ok=True)
        (folder / "openapi.yaml").write_text(api[0] if api else contract(), encoding="utf-8")
        (folder / "weave.yaml").write_text(text, encoding="utf-8")
        kept.append({
            "name": f"{PREFIX}{name}: {what}",
            "input": {"weave": f"conformance/declarations/fixtures/history/{name}/weave.yaml"},
            "answer": f"answers/history-{name}.json",
        })
    cases["cases"] = kept
    CASES.write_text(json.dumps(cases, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")


main()
