"""The cases of the totals of an item: what they ask, what they compare with, and what does not fit.

Run it from any folder: it writes the fixtures below fixtures/totals/ and their entries of cases.json. The answers
are written by the Java build, as README.md says.
"""
import json
from pathlib import Path

HERE = Path(__file__).parent
FIXTURES = HERE / "fixtures" / "totals"
CASES = HERE / "cases.json"
PREFIX = "totals: "


def paths(plural, schema, parameters=""):
    content = f'content: {{ application/json: {{ schema: {{ $ref: "#/components/schemas/{schema}" }} }} }}'
    many = f'content: {{ application/json: {{ schema: {{ type: array, items: {{ $ref: "#/components/schemas/{schema}" }} }} }} }}'
    return f"""  /{plural}:
    get: {{ {parameters}responses: {{ "200": {{ description: OK, {many} }} }} }}
    post: {{ requestBody: {{ required: true, {content} }}, responses: {{ "201": {{ description: Made, {content} }} }} }}
"""


BODY = "requestBody: { required: true, content: { application/json: { schema: { type: object, required: [open], properties: { open: { type: number } } } } } }, "


def block(body):
    return f"""  /customers/{{id}}/block:
    parameters: [ {{ name: id, in: path, required: true, schema: {{ type: string }} }} ]
    post: {{ {body}responses: {{ "200": {{ description: OK, content: {{ application/json: {{ schema: {{ $ref: "#/components/schemas/Customer" }} }} }} }} }} }}
"""


def contract(parameters="", body=""):
    return ("""openapi: 3.1.0
info: { title: Totals, version: 1.0.0 }
paths:
""" + paths("customers", "Customer", parameters) + block(body) + paths("invoices", "Invoice") + """components:
  schemas:
    Customer:
      type: object
      required: [id, open, name, limit, secret, status]
      properties:
        id: { type: string, readOnly: true }
        open: { type: number, readOnly: true }
        invoices: { type: integer, readOnly: true }
        name: { type: string }
        limit: { type: number }
        note: { type: string }
        secret: { type: string, writeOnly: true }
        label: { type: string, readOnly: true }
        status: { type: string, readOnly: true, enum: [new, blocked], default: new }
    Invoice:
      type: object
      required: [id, customer, amount, lines, paid]
      properties:
        id: { type: string, readOnly: true }
        customer: { type: string }
        amount: { type: number }
        lines: { type: integer }
        paid: { type: boolean }
""")


RULES = """below: { inputs: { asked: number }, returns: boolean, result: asked < 10 }
"""

BY_CUSTOMER = "{ sum: amount, of: /invoices, where: { customer: stored.id } }"


def weave(totals, customers="", invoices="{}", actions="{ block: { from: new, to: blocked } }"):
    return f"""openapi: openapi.yaml
rules: rules.yaml
context: {{ paid: true, from: 5 }}
resources:
  /customers:
    totals: {totals}
    state: status
    actions: {actions}
{customers}  /invoices: {invoices}
"""


def ruled(asked):
    return weave(f"{{ open: {BY_CUSTOMER} }}", invoices=f"""
    references: {{ customer: /customers }}
    hooks: {{ usecase.beforeCreate: asks }}
    ruleBindings: {{ asks: {{ rule: below, inputs: {{ asked: {asked} }} }} }}""")


SORTED = 'parameters: [ { name: sort, in: query, schema: { type: string, enum: [open, -open] } } ], '
FOUND = 'parameters: [ { name: open, in: query, schema: { type: number } } ], '

ALL = [
    ("sum", "the sum of the items that name this one", weave(f"{{ open: {BY_CUSTOMER} }}")),
    ("count", "conditions in the order of their properties, on what is stored and what is fixed",
     weave("{ invoices: { count: /invoices, where: { paid: context.paid, amount: { atMost: stored.limit, atLeast: context.from }, customer: stored.id } } }")),
    ("both", "two totals, one of every item, and one of a whole number for any number",
     weave("{ open: { sum: lines, of: /invoices }, invoices: { count: /customers } }")),
    ("missing", "a property that the contract lacks", weave(f"{{ owed: {BY_CUSTOMER} }}")),
    ("writable", "a property that a caller can write", weave(f"{{ limit: {BY_CUSTOMER} }}")),
    ("text", "a property that is no number", weave("{ label: { count: /invoices } }")),
    ("whole", "a sum of decimals for a whole number", weave("{ invoices: { sum: amount, of: /invoices } }")),
    ("column", "a column for what is not stored", weave(f"{{ open: {BY_CUSTOMER} }}", "    columns: { open: owed }\n")),
    ("set", "an action that would write it",
     weave(f"{{ open: {BY_CUSTOMER} }}", actions="{ block: { from: new, to: blocked, set: { open: open } } }"), contract(body=BODY)),
    ("own", "a store of the application", weave(f"{{ open: {BY_CUSTOMER} }}", "    driven: own\n")),
    ("own-asked", "items outside the tables", weave(f"{{ open: {BY_CUSTOMER} }}", invoices="{ driven: own }")),
    ("nowhere", "a path that the contract lacks", weave("{ open: { sum: amount, of: /bills } }")),
    ("proposed", "a value of a proposal, which a read has none of",
     weave("{ open: { sum: amount, of: /invoices, where: { customer: proposed.id } } }")),
    ("optional", "a condition with a value that may be missing",
     weave("{ open: { sum: amount, of: /invoices, where: { customer: stored.note } } }")),
    ("secret", "a condition with a value that nobody may read",
     weave("{ open: { sum: amount, of: /invoices, where: { customer: stored.secret } } }")),
    ("type", "a condition with a value of another type",
     weave("{ open: { sum: amount, of: /invoices, where: { customer: stored.limit } } }")),
    ("total", "a condition with another total",
     weave("{ invoices: { count: /invoices }, open: { sum: amount, of: /invoices, where: { amount: stored.invoices } } }")),
    ("of-total", "the sum of a total", weave(f"{{ open: {BY_CUSTOMER}, invoices: {{ sum: open, of: /customers }} }}")),
    ("several", "every total that does not fit, in the order of the file",
     weave("{ owed: { count: /invoices }, label: { count: /invoices } }")),
    ("form", "a form that is no total", weave("{ open: stored.limit }")),
    ("sort", "a list in the order of a total", weave(f"{{ open: {BY_CUSTOMER} }}"), contract(SORTED)),
    ("search", "a search for a total", weave(f"{{ open: {BY_CUSTOMER} }}"), contract(FOUND)),
    ("rule-referenced", "a rule that reads the total of another item", ruled("referenced.customer.open")),
    ("rule-sum", "a rule that adds up totals", ruled("{ sum: open, of: /customers }")),
    ("rule-stored", "a rule that reads the total of its own item",
     weave(f"{{ open: {BY_CUSTOMER} }}", """    hooks: { usecase.beforeBlock: asks }
    ruleBindings: { asks: { rule: below, inputs: { asked: stored.open } } }
""")),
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
            "input": {"weave": f"conformance/declarations/fixtures/totals/{name}/weave.yaml"},
            "answer": f"answers/totals-{name}.json",
        })
    cases["cases"] = kept
    CASES.write_text(json.dumps(cases, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")


main()
