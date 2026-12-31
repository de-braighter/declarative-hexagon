"""The cases of rules that ask other items: what they may ask, what they compare with, and what does not fit.

Run it from any folder: it writes the fixtures below fixtures/asking/ and their entries of cases.json. The answers
are written by the Java build, as README.md says.
"""
import json
from pathlib import Path

HERE = Path(__file__).parent
FIXTURES = HERE / "fixtures" / "asking"
CASES = HERE / "cases.json"
PREFIX = "asking: "


def paths(plural, schema, action=""):
    body = f'{{ required: true, content: {{ application/json: {{ schema: {{ $ref: "#/components/schemas/{schema}" }} }} }} }}'
    ok = f'{{ description: OK, content: {{ application/json: {{ schema: {{ $ref: "#/components/schemas/{schema}" }} }} }} }}'
    return f"""  /{plural}:
    post: {{ requestBody: {body}, responses: {{ "201": {ok} }} }}
  /{plural}/{{id}}:
    parameters: [ {{ $ref: "#/components/parameters/id" }} ]
    get: {{ responses: {{ "200": {ok} }} }}
{action}"""


MOVE = """  /bookings/{id}/move:
    parameters: [ { $ref: "#/components/parameters/id" } ]
    post:
      requestBody: { required: true, content: { application/json: { schema: { type: object, required: [until], properties: { until: { type: string } } } } } }
      responses: { "200": { description: OK, content: { application/json: { schema: { $ref: "#/components/schemas/Booking" } } } } }
"""

CONTRACT = ("""openapi: 3.1.0
info: { title: Asking, version: 1.0.0 }
paths:
""" + paths("rooms", "Room") + paths("bookings", "Booking", MOVE) + """components:
  parameters:
    id: { name: id, in: path, required: true, schema: { type: string } }
  schemas:
    Room:
      type: object
      required: [id, seats, area, open, secret, floor]
      properties:
        id: { type: string, readOnly: true }
        seats: { type: integer }
        area: { type: number }
        open: { type: boolean }
        floor: { type: [string, "null"] }
        secret: { type: string, writeOnly: true }
        note: { type: string }
    Booking:
      type: object
      required: [id, room, until, persons, fee, status]
      properties:
        id: { type: string, readOnly: true }
        room: { type: string }
        second: { type: string }
        until: { type: string }
        persons: { type: integer }
        fee: { type: number }
        tags: { type: array, items: { type: string } }
        moved: { type: string, readOnly: true }
        status: { type: string, readOnly: true, enum: [open, moved], default: open }
""")

RULES = """whole: { inputs: { asked: integer }, returns: boolean, result: asked < 10 }
decimal: { inputs: { asked: number }, returns: boolean, result: asked < 10 }
text: { inputs: { asked: string }, returns: boolean, result: asked != 'x' }
truth: { inputs: { asked: boolean }, returns: boolean, result: asked }
"""


def weave(rule, asked, hook="usecase.beforeCreate", rooms="{}", bookings="", checks="", actions="{ move: { from: open, to: moved, set: { moved: until } } }"):
    return f"""openapi: openapi.yaml
rules: rules.yaml
context: {{ limit: 5, name: hall }}
resources:
  /rooms: {rooms}
  /bookings:
    references: {{ room: /rooms, second: /rooms }}
    state: status
    actions: {actions}
{bookings}    hooks: {{ {hook}: asks }}
    ruleBindings:
      asks:
        rule: {rule}
        inputs: {{ asked: {asked} }}
{checks}"""


MOVES = "usecase.beforeMove"
# The name, what it holds, and the weave file.
ALL = [
    ("referenced", "a property of the item that a reference names", weave("whole", "referenced.room.seats")),
    ("referenced-wider", "an integer for a rule that takes any number", weave("decimal", "referenced.room.seats")),
    ("referenced-action", "a reference of the stored item before an action", weave("truth", "referenced.room.open", MOVES)),
    ("referenced-unknown", "a property that is no reference", weave("whole", "referenced.until.seats")),
    ("referenced-optional", "a reference that may be missing", weave("whole", "referenced.second.seats")),
    ("referenced-missing", "a property that the other contract lacks", weave("whole", "referenced.room.beds")),
    ("referenced-note", "a property that the other item may lack", weave("text", "referenced.room.note")),
    ("referenced-secret", "a property that nobody may read", weave("text", "referenced.room.secret")),
    ("referenced-null", "a property that may be null", weave("text", "referenced.room.floor")),
    ("referenced-type", "a property of another type", weave("whole", "referenced.room.open")),
    ("referenced-own", "a reference to items outside the tables", weave("whole", "referenced.room.seats", rooms="{ driven: own }")),
    ("count", "every item", weave("whole", "{ count: /rooms }")),
    ("count-where", "conditions in the order of their properties",
     weave("whole", "{ count: /bookings, where: { until: { atMost: proposed.until, above: context.name }, room: proposed.room, persons: { is: proposed.persons } } }")),
    ("count-text", "a count for a rule that takes a text", weave("text", "{ count: /rooms }")),
    ("count-nullable", "a condition on a property that may be null", weave("whole", "{ count: /rooms, where: { floor: context.name } }")),
    ("count-nowhere", "a path that the contract lacks", weave("whole", "{ count: /halls }")),
    ("count-own", "items outside the tables", weave("whole", "{ count: /rooms }", rooms="{ driven: own }")),
    ("sum", "an integer property", weave("whole", "{ sum: seats, of: /rooms }")),
    ("sum-decimal", "a decimal for a rule that takes an integer", weave("whole", "{ sum: area, of: /rooms }")),
    ("sum-text", "a property that is no number", weave("whole", "{ sum: note, of: /rooms }")),
    ("sum-missing", "a property that the other contract lacks", weave("whole", "{ sum: beds, of: /rooms }")),
    ("where-missing", "a condition on a property that the other contract lacks", weave("whole", "{ count: /rooms, where: { beds: proposed.persons } }")),
    ("where-list", "a condition on a list", weave("whole", "{ count: /bookings, where: { tags: proposed.room } }")),
    ("where-type", "a condition with a value of another type", weave("whole", "{ count: /bookings, where: { until: proposed.persons } }")),
    ("where-truth", "an order of truth values", weave("whole", "{ count: /rooms, where: { open: { below: context.limit } } }")),
    ("where-optional", "a condition with a value that may be missing", weave("whole", "{ count: /bookings, where: { room: proposed.second } }")),
    ("where-context", "a fixed value of another type", weave("whole", "{ count: /bookings, where: { until: context.limit } }")),
    ("where-word", "a comparison that does not exist", weave("whole", "{ count: /bookings, where: { until: { before: proposed.until } } }")),
    ("where-source", "a value without a source", weave("whole", "{ count: /bookings, where: { until: tomorrow } }")),
    ("where-action", "the input of an action, which nothing else uses", weave("whole", "{ count: /bookings, where: { until: { above: input.until }, room: stored.room } }", MOVES, actions="{ move: { from: open, to: moved } }")),
    ("where-proposed", "a proposal before an action", weave("whole", "{ count: /bookings, where: { room: proposed.room } }", MOVES)),
    ("usecase-own", "a use case of the application", weave("whole", "{ count: /rooms }", bookings="    usecase: own\n", actions="{}")),
    ("checks", "examples that say what other items answer",
     weave("whole", "{ count: /rooms }", checks="        checks:\n          - { proposed: { persons: 1 }, others: { asked: 9 }, allowed: true }\n          - { proposed: { persons: 1 }, others: { asked: 10 }, allowed: false }\n")),
    ("checks-silent", "an example that leaves out what other items answer",
     weave("whole", "{ count: /rooms }", checks="        checks:\n          - { proposed: { persons: 1 }, allowed: true }\n")),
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
            "input": {"weave": f"conformance/declarations/fixtures/asking/{name}/weave.yaml"},
            "answer": f"answers/asking-{name}.json",
        })
    cases["cases"] = kept
    CASES.write_text(json.dumps(cases, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")


main()
