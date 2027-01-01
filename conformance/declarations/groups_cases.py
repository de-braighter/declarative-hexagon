"""The cases of the resources whose items are groups of others: their keys, their totals, and what does not fit.

Run it from any folder: it writes the fixtures below fixtures/groups/ and their entries of cases.json. The answers
are written by the Java build, as README.md says.
"""
import json
from pathlib import Path

HERE = Path(__file__).parent
FIXTURES = HERE / "fixtures" / "groups"
CASES = HERE / "cases.json"
PREFIX = "groups: "

OK = "description: OK, content: { application/json: { schema: "


def contract(required="id", more="", tag="", bills="amount"):
    sale = '{ $ref: "#/components/schemas/Sale" }'
    bill = '{ $ref: "#/components/schemas/Bill" }'
    body = f"requestBody: {{ required: true, content: {{ application/json: {{ schema: {bill} }} }} }}"
    return f"""openapi: 3.1.0
info: {{ title: Groups, version: 1.0.0 }}
paths:
  /bills:
    post: {{ {body}, responses: {{ "201": {{ {OK}{bill} }} }} }} }} }}
  /sales:
    get: {{ responses: {{ "200": {{ {OK}{{ type: array, items: {sale} }} }} }} }} }} }}
{more}  /sales/{{id}}:
    parameters: [ {{ name: id, in: path, required: true, schema: {{ type: string }} }} ]
    get: {{ responses: {{ "200": {{ {tag}{OK}{sale} }} }} }} }} }}
components:
  schemas:
    Bill:
      type: object
      required: [{bills}]
      properties:
        id: {{ type: string, readOnly: true }}
        customer: {{ type: string }}
        issued: {{ type: string, format: date }}
        amount: {{ type: number }}
        pieces: {{ type: integer }}
        secret: {{ type: integer, writeOnly: true }}
        sales: {{ type: integer, readOnly: true }}
        tags: {{ type: array, items: {{ type: string }} }}
        status: {{ type: string, enum: [open, paid] }}
    Sale:
      type: object
      required: [{required}]
      properties:
        id: {{ type: string, readOnly: true }}
        month: {{ type: string }}
        amount: {{ type: number }}
        bills: {{ type: integer }}
"""


POST = '    post: { requestBody: { required: true, content: { application/json: { schema: { $ref: "#/components/schemas/Sale" } } } }, responses: { "201": { description: Made, content: { application/json: { schema: { $ref: "#/components/schemas/Sale" } } } } } }\n'
TAG = "headers: { ETag: { schema: { type: string } } }, "


def weave(by="{ month: { month: issued } }", totals="{ amount: { sum: amount }, bills: { count: true } }", where="", of="/bills", more="", bills="", top=""):
    return f"""openapi: openapi.yaml
rules: rules.yaml
context: {{ paid: paid, least: 5 }}
{top}resources:
  /bills:
{bills}  /sales:
    groups:
      of: {of}
{where}      by: {by}
      totals: {totals}
{more}"""


ALL = [
    ("month", "the month of a date, a sum and a count", weave()),
    ("where", "the year of a date, and conditions with the context",
     weave("{ month: { year: issued } }", where="      where: { status: context.paid, amount: { atLeast: context.least, below: context.least } }\n")),
    ("several-keys", "two keys in the order of their names, a quarter and a whole number", weave("{ month: { quarter: issued }, bills: pieces }", "{ amount: { sum: amount } }")),
    ("required", "a required key whose property each item has", weave("{ month: issued }"), contract("id, month, amount, bills", bills="issued, amount")),
    ("required-later", "a required key that an item can lack", weave(), contract("id, month")),
    ("missing", "properties that the contract lacks", weave("{ month: { month: issued }, year: { year: issued } }", "{ amount: { sum: amount }, bills: { count: true }, total: { sum: amount } }")),
    ("no-value", "a property that gets no value", weave(totals="{ amount: { sum: amount } }")),
    ("id", "the id as a key", weave("{ id: customer, month: { month: issued } }")),
    ("no-such-key", "a key that the other contract lacks", weave("{ month: due }")),
    ("no-date", "the month of a text", weave("{ month: { month: customer } }")),
    ("date-of-whole", "the month of a whole number", weave("{ month: { month: pieces } }")),
    ("decimal-key", "a decimal as a key", weave("{ amount: amount, month: issued }", "{ bills: { count: true } }")),
    ("list-key", "a list as a key", weave("{ month: tags }")),
    ("other-type", "a key of another type", weave("{ month: pieces }")),
    ("write-only", "properties that nobody reads", weave("{ bills: secret, month: issued }", "{ amount: { sum: secret } }")),
    ("no-number", "a sum of texts", weave(totals="{ amount: { sum: customer }, bills: { count: true } }")),
    ("sum-of-decimals", "decimals that add up to a whole number", weave(totals="{ amount: { sum: pieces }, bills: { sum: amount } }")),
    ("text-total", "a total in a text", weave("{ bills: pieces }", "{ month: { count: true }, amount: { sum: amount } }")),
    ("both", "a property as a key and as a total", weave("{ bills: pieces, month: issued }")),
    ("stored", "a condition with the item", weave(where="      where: { customer: stored.month }\n")),
    ("no-such-condition", "a condition on a property that the other contract lacks", weave(where="      where: { due: context.paid }\n")),
    ("no-such-context", "a condition with a context that is not there", weave(where="      where: { status: context.open }\n")),
    ("unknown", "groups of a resource that is not there", weave(of="/offers")),
    ("self", "groups of itself", weave(of="/sales")),
    ("own", "a store of the application", weave(more="    driven: own\n")),
    ("of-own", "groups of items in a store of the application", weave(bills="    driven: own\n")),
    ("written", "a contract that lets somebody write", weave(), contract(more=POST)),
    ("tag", "a contract with an ETag", weave(), contract(tag=TAG)),
    ("beside", "words that have no effect", weave(more="    table: sums\n    columns: { month: m }\n    references: { month: /bills }\n    numbers: { bills: {} }\n")),
    ("asked", "a total and a reference that name groups", weave(bills="    references: { customer: /sales }\n    totals: { sales: { count: /sales } }\n")),
    ("period", "a period that nobody knows", weave("{ month: { week: issued } }")),
    ("no-totals", "groups without a total", weave(totals="{}")),
]


def main():
    cases = json.loads(CASES.read_text(encoding="utf-8"))
    kept = [case for case in cases["cases"] if not case["name"].startswith(PREFIX)]
    for name, what, text, *api in ALL:
        folder = FIXTURES / name
        folder.mkdir(parents=True, exist_ok=True)
        (folder / "openapi.yaml").write_text(api[0] if api else contract(), encoding="utf-8")
        (folder / "rules.yaml").write_text("bound: { inputs: { amount: number }, returns: boolean, result: amount > 1 }\n", encoding="utf-8")
        (folder / "weave.yaml").write_text(text, encoding="utf-8")
        kept.append({
            "name": f"{PREFIX}{name}: {what}",
            "input": {"weave": f"conformance/declarations/fixtures/groups/{name}/weave.yaml"},
            "answer": f"answers/groups-{name}.json",
        })
    cases["cases"] = kept
    CASES.write_text(json.dumps(cases, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")


main()
