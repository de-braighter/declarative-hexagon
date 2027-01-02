"""The cases of rule inputs that take the first of several sources that has a value: what may lack one, and what does not fit.

Run it from any folder: it writes the fixtures below fixtures/first/ and their entries of cases.json. The answers
are written by the Java build, as README.md says.
"""
import json
from pathlib import Path

HERE = Path(__file__).parent
FIXTURES = HERE / "fixtures" / "first"
CASES = HERE / "cases.json"
PREFIX = "first: "


def content(schema):
    return f'content: {{ application/json: {{ schema: {schema} }} }}'


def paths(plural, schema):
    item = content(f'{{ $ref: "#/components/schemas/{schema}" }}')
    one = '    parameters: [ { $ref: "#/components/parameters/id" } ]\n'
    return f"""  /{plural}:
    post: {{ requestBody: {{ required: true, {item} }}, responses: {{ "201": {{ description: Created, {item} }} }} }}
  /{plural}/{{id}}:
{one}    get: {{ responses: {{ "200": {{ description: OK, {item} }} }} }}
    put: {{ requestBody: {{ required: true, {item} }}, responses: {{ "200": {{ description: OK, {item} }} }} }}
"""


CLOSE = f"""  /entries/{{id}}/close:
    parameters: [ {{ $ref: "#/components/parameters/id" }} ]
    post:
      requestBody: {{ {content('{ type: object, properties: { rebate: { type: number }, word: { type: string }, given: { type: number, readOnly: true } } }')} }}
      responses: {{ "200": {{ description: OK, {content('{ $ref: "#/components/schemas/Entry" }')} }} }}
"""

CONTRACT = f"""openapi: 3.1.0
info: {{ title: First, version: 1.0.0 }}
paths:
{paths("services", "Service")}{paths("entries", "Entry")}{CLOSE}components:
  parameters:
    id: {{ name: id, in: path, required: true, schema: {{ type: string }} }}
  schemas:
    Service:
      type: object
      required: [id]
      properties:
        id: {{ type: string, readOnly: true }}
        price: {{ type: number }}
        floor: {{ type: [number, "null"] }}
        text: {{ type: string }}
        secret: {{ type: number, writeOnly: true }}
    Limited: {{ type: number, minimum: 0, maximum: 10 }}
    Entry:
      type: object
      required: [id, service, hours, status]
      properties:
        id: {{ type: string, readOnly: true }}
        service: {{ type: string }}
        second: {{ type: string }}
        hours: {{ type: number }}
        price: {{ type: number }}
        empty: {{ type: [number, "null"] }}
        small: {{ type: number, minimum: 0, maximum: 9 }}
        text: {{ type: string }}
        secret: {{ type: number, writeOnly: true }}
        amount: {{ type: number, readOnly: true }}
        rebate: {{ type: number, readOnly: true }}
        noted: {{ type: string, readOnly: true }}
        said: {{ type: number, readOnly: true }}
        status: {{ type: string, readOnly: true, enum: [open, closed], default: open }}
"""

RULES = """amount: { inputs: { asked: number }, returns: number, result: asked * 2 }
limited: { inputs: { asked: "openapi#/components/schemas/Limited" }, returns: boolean, result: asked < 5 }
decimal: { inputs: { asked: number }, returns: boolean, result: asked < 5 }
text: { inputs: { asked: string }, returns: boolean, result: asked != 'x' }
"""


KEPT = "rebate: rebate, noted: word, said: given"


def weave(rule, asked, hook="usecase.beforeCreate", store="", checks="", entries="", kept=KEPT):
    return f"""openapi: openapi.yaml
rules: rules.yaml
context: {{ limit: 5 }}
resources:
  /services: {{}}
  /entries:
    references: {{ service: /services, second: /services }}
    state: status
    actions: {{ close: {{ from: open, to: closed, set: {{ {kept} }} }} }}
{entries}    hooks: {{ {hook}: counts }}
    ruleBindings:
      counts:
        rule: {rule}
        inputs: {{ asked: {asked} }}
{store}{checks}"""


STORE = "        store: { amount: $ }\n"
CHANGED = "usecase.beforeUpdate"
CLOSED = "usecase.beforeClose"


def amount(asked, **more):
    return weave("amount", asked, store=STORE, **more)


# The name, what it holds, and the weave file.
ALL = [
    ("proposed", "a property that the proposal may lack", amount("{ first: [proposed.price], else: 0 }")),
    ("null", "a property that may be null", amount("{ first: [proposed.empty], else: 0 }")),
    ("stored", "the stored value behind the proposed one", amount("{ first: [proposed.price, stored.price], else: 0 }", hook=CHANGED)),
    ("stored-create", "a stored value before a creation", amount("{ first: [proposed.price, stored.price], else: 0 }")),
    ("referenced", "a property that the other item may lack", amount("{ first: [proposed.price, referenced.service.price], else: 1.50 }")),
    ("referenced-null", "a property of the other item that may be null", amount("{ first: [referenced.service.floor], else: 0 }")),
    ("referenced-optional", "a reference that may be missing", amount("{ first: [referenced.second.price], else: 0 }")),
    ("referenced-twice", "two sources that ask another item", amount("{ first: [referenced.second.price, referenced.service.price], else: 0 }")),
    ("referenced-missing", "a property that the other contract lacks", amount("{ first: [referenced.service.cost], else: 0 }")),
    ("referenced-secret", "a property that nobody may read", amount("{ first: [referenced.service.secret], else: 0 }")),
    ("referenced-type", "a property of the other item of another type", amount("{ first: [referenced.service.text], else: 0 }")),
    ("referenced-none", "a property that is no reference", amount("{ first: [referenced.hours.price], else: 0 }")),
    ("unfilled", "a stored property that nothing has filled yet", weave("decimal", "{ first: [stored.rebate, stored.price], else: 0 }", hook=CLOSED)),
    ("action", "a stored property before an action", weave("limited", "{ first: [stored.small], else: 0 }", hook=CLOSED)),
    ("input", "an input that the action does not require", weave("text", "{ first: [input.word, stored.text], else: none }", hook=CLOSED, kept="rebate: rebate, said: given")),
    ("input-computed", "an input that no caller writes", weave("limited", "{ first: [input.given], else: 0 }", hook=CLOSED)),
    ("input-none", "an input that the action lacks", weave("text", "{ first: [input.words], else: none }", hook=CLOSED)),
    ("input-create", "an input before a creation", weave("text", "{ first: [input.word], else: none }")),
    ("action-proposed", "a proposal before an action", weave("text", "{ first: [proposed.text], else: none }", hook=CLOSED)),
    ("computed", "a property that no caller writes", amount("{ first: [proposed.amount], else: 0 }")),
    ("secret", "a stored property that nobody may read", amount("{ first: [stored.secret], else: 0 }", hook=CHANGED)),
    ("missing", "a property that the contract lacks", amount("{ first: [proposed.cost], else: 0 }")),
    ("type", "a property of another type", amount("{ first: [proposed.text], else: 0 }")),
    ("bounds", "a property that allows more than the rule", weave("limited", "{ first: [proposed.price], else: 0 }")),
    ("else-type", "a substitute of another type", amount("{ first: [proposed.price], else: none }")),
    ("else-bounds", "a substitute outside the bounds", weave("limited", "{ first: [proposed.small], else: 11 }")),
    ("else-missing", "no substitute", amount("{ first: [proposed.price] }")),
    ("else-null", "null as the substitute", amount("{ first: [proposed.price], else: null }")),
    ("nothing", "no source", amount("{ first: [], else: 0 }")),
    ("context", "a fixed value among the sources", amount("{ first: [proposed.price, context.limit], else: 0 }")),
    ("count", "a count among the sources", amount("{ first: [{ count: /services }], else: 0 }")),
    ("usecase-own", "another item and a use case of the application",
     amount("{ first: [referenced.service.price], else: 0 }", entries="    usecase: own\n")),
    ("checks", "examples with and without a value",
     amount("{ first: [proposed.price, referenced.service.price], else: 1 }", checks="""        checks:
          - { proposed: { price: 4 }, others: { asked: 9 }, allowed: true, outputs: { amount: 8 } }
          - { proposed: { price: null }, others: { asked: 9 }, allowed: true, outputs: { amount: 18 } }
          - { proposed: {}, others: { asked: null }, allowed: true, outputs: { amount: 2 } }
          - { proposed: {}, allowed: true, outputs: { amount: 2 } }
""")),
    ("checks-wrong", "an example with another result",
     amount("{ first: [proposed.price], else: 1 }", checks="        checks:\n          - { proposed: {}, allowed: true, outputs: { amount: 0 } }\n")),
]


def main():
    cases = json.loads(CASES.read_text(encoding="utf-8"))
    kept = [case for case in cases["cases"] if not case["name"].startswith(PREFIX)]
    for name, what, text in ALL:
        folder = FIXTURES / name
        folder.mkdir(parents=True, exist_ok=True)
        (folder / "openapi.yaml").write_text(CONTRACT, encoding="utf-8")
        (folder / "rules.yaml").write_text(RULES, encoding="utf-8")
        (folder / "weave.yaml").write_text(text, encoding="utf-8")
        kept.append({
            "name": f"{PREFIX}{name}: {what}",
            "input": {"weave": f"conformance/declarations/fixtures/first/{name}/weave.yaml"},
            "answer": f"answers/first-{name}.json",
        })
    cases["cases"] = kept
    CASES.write_text(json.dumps(cases, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")


main()
