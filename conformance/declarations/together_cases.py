"""The cases of an action with several items: how a contract offers it, and what does not fit.

Run it from any folder: it writes the fixtures below fixtures/together/ and their entries of cases.json. The
answers are written by the Java build, as README.md says.
"""
import json
from pathlib import Path

HERE = Path(__file__).parent
FIXTURES = HERE / "fixtures" / "together"
CASES = HERE / "cases.json"
PREFIX = "together: "
IDS = "ids: { type: array, items: { type: string }, minItems: 1, maxItems: 50, uniqueItems: true }"
ITEMS = 'responses: { "200": { description: OK, content: { application/json: { schema: { type: array, items: { $ref: "#/components/schemas/Bill" } } } } } }'
ITEM = 'responses: { "200": { description: OK, content: { application/json: { schema: { $ref: "#/components/schemas/Bill" } } } } }'


def body(ids=IDS, more=", issued: { type: string, format: date }", required="[ids, issued]", needed="required: true, "):
    schema = f"{{ type: object, required: {required}, properties: {{ {ids}{more} }} }}"
    return f"requestBody: {{ {needed}content: {{ application/json: {{ schema: {schema} }} }} }}"


def post(asked=None, answer=ITEMS, before=""):
    return f"post: {{ {before}{asked if asked is not None else body()}, {answer} }}"


def contract(send=None, more=""):
    place = "    parameters: [ { name: id, in: path, required: true, schema: { type: string } } ]"
    return f"""openapi: 3.1.0
info: {{ title: Together, version: 1.0.0 }}
paths:
  /bills:
    get: {{ {ITEMS} }}
  /bills/send:
    {send or post()}
  /bills/{{id}}/send:
{place}
    post: {{ requestBody: {{ required: true, content: {{ application/json: {{ schema: {{ type: object, required: [issued], properties: {{ issued: {{ type: string, format: date }} }} }} }} }} }}, {ITEM} }}
  /bills/{{id}}/pay:
{place}
    post: {{ {ITEM} }}
{more}components:
  securitySchemes:
    signIn: {{ type: http, scheme: bearer }}
  schemas:
    Bill:
      type: object
      required: [id, status]
      properties:
        id: {{ type: string, readOnly: true }}
        issued: {{ type: string, format: date, readOnly: true }}
        status: {{ type: string, readOnly: true, enum: [draft, sent, paid], default: draft }}
"""


WEAVE = """openapi: openapi.yaml
resources:
  /bills:
    state: status
    actions:
      send: { from: draft, to: sent, set: { issued: issued } }
      pay: { from: sent, to: paid }
"""
PAY = f"  /bills/pay:\n    {post(body(more='', required='[ids]'))}\n"

ALL = [
    ("fits", "two actions with several items", contract(more=PAY)),
    ("closed", "another role than for one item", contract(post(before="security: [ { signIn: [CLERK] } ], "))),
    ("hidden", "a hidden call with several items", contract(), WEAVE + "hide: [ POST /bills/send ]\n"),
    ("no-body", "no body", contract(f"post: {{ {ITEMS} }}")),
    ("optional-body", "a body that may be missing", contract(post(body(needed="")))),
    ("optional-ids", "ids that may be missing", contract(post(body(required="[issued]")))),
    ("no-ids", "a body without ids", contract(post(body("", "issued: { type: string, format: date }", "[issued]")))),
    ("no-most", "ids without a bound",
     contract(post(body("ids: { type: array, items: { type: string }, minItems: 1, uniqueItems: true }")))),
    ("too-many", "a bound that is too high", contract(post(body(IDS.replace("50", "1001"))))),
    ("empty", "an empty list", contract(post(body(IDS.replace("minItems: 1, ", ""))))),
    ("twice", "ids that may come twice", contract(post(body(IDS.replace(", uniqueItems: true", ""))))),
    ("whole-ids", "ids that are numbers", contract(post(body(IDS.replace("type: string", "type: integer"))))),
    ("other-body", "another body than for one item", contract(post(body(more="", required="[ids]")))),
    ("one-answer", "an answer of one item", contract(post(answer=ITEM))),
    ("no-answer", "no answer 200", contract(post(answer='responses: { "204": { description: Done } }'))),
    ("parameter", "a parameter",
     contract(post(before="parameters: [ { name: dry, in: query, schema: { type: boolean } } ], "))),
    ("other-method", "a method beside POST", contract(post() + f"\n    get: {{ {ITEMS} }}")),
    ("store", "a store of the application", contract(), WEAVE + "    driven: own\n"),
    ("own-open", "items of their owner for everybody", contract(), WEAVE + "    own: { by: id }\n"),
    ("no-action", "an action that the weave file lacks", contract(),
     WEAVE.replace("      send: { from: draft, to: sent, set: { issued: issued } }\n", "")),
]


def main():
    cases = json.loads(CASES.read_text(encoding="utf-8"))
    kept = [case for case in cases["cases"] if not case["name"].startswith(PREFIX)]
    for name, what, api, *weave in ALL:
        folder = FIXTURES / name
        folder.mkdir(parents=True, exist_ok=True)
        (folder / "openapi.yaml").write_text(api, encoding="utf-8")
        (folder / "weave.yaml").write_text(weave[0] if weave else WEAVE, encoding="utf-8")
        kept.append({
            "name": f"{PREFIX}{name}: {what}",
            "input": {"weave": f"conformance/declarations/fixtures/together/{name}/weave.yaml"},
            "answer": f"answers/together-{name}.json",
        })
    cases["cases"] = kept
    CASES.write_text(json.dumps(cases, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")


main()
