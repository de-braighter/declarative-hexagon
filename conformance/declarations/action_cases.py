"""The cases of rules that stand before an action: what they may read, what fills it, and what they may say.

Run it from any folder: it writes the fixtures below fixtures/action/ and their entries of cases.json. The answers
are written by the Java build, as README.md says.
"""
import json
from pathlib import Path

HERE = Path(__file__).parent
FIXTURES = HERE / "fixtures" / "action"
CASES = HERE / "cases.json"
PREFIX = "action: "

CONTRACT = """openapi: 3.1.0
info: { title: Claims, version: 1.0.0 }
paths:
  /claims:
    post:
      requestBody: { $ref: "#/components/requestBodies/Claim" }
      responses: { "201": { $ref: "#/components/responses/Claim" } }
  /claims/{id}:
    parameters: [ { $ref: "#/components/parameters/id" } ]
    get:
      responses:
        "200":
          description: OK
          headers: { ETag: { schema: { type: string } } }
          content: { application/json: { schema: { $ref: "#/components/schemas/Claim" } } }
    put:
      parameters: [ { $ref: "#/components/parameters/ifMatch" } ]
      requestBody: { $ref: "#/components/requestBodies/Claim" }
      responses: { "200": { $ref: "#/components/responses/Claim" } }
  /claims/{id}/decline:
    parameters: [ { $ref: "#/components/parameters/id" } ]
    post:
      parameters: [ { $ref: "#/components/parameters/ifMatch" } ]
      requestBody:
        required: true
        content:
          application/json:
            schema:
              type: object
              required: [reason]
              properties: { reason: { type: string, minLength: 5 }, aside: { type: string } }
      responses: { "200": { $ref: "#/components/responses/Claim" } }
  /claims/{id}/pay:
    parameters: [ { $ref: "#/components/parameters/id" } ]
    post:
      parameters: [ { $ref: "#/components/parameters/ifMatch" } ]
      requestBody:
        content: { application/json: { schema: { type: object, required: [slip], properties: { slip: { type: string } } } } }
      responses: { "200": { $ref: "#/components/responses/Claim" } }
components:
  parameters:
    id: { name: id, in: path, required: true, schema: { type: string } }
    ifMatch: { name: If-Match, in: header, required: true, schema: { type: string } }
  schemas:
    Claim:
      type: object
      required: [id, amount, status]
      properties:
        id: { type: string, readOnly: true }
        amount: { type: number }
        status: { type: string, readOnly: true, enum: [open, declined, paid], default: open }
        note: { type: string, readOnly: true }
        slip: { type: string, readOnly: true }
  requestBodies:
    Claim: { required: true, content: { application/json: { schema: { $ref: "#/components/schemas/Claim" } } } }
  responses:
    Claim: { description: OK, content: { application/json: { schema: { $ref: "#/components/schemas/Claim" } } } }
"""
RULES = """wellFounded:
  inputs: { amount: number, reason: string }
  returns: boolean
  result: amount < 1000 or utf16Length(reason) >= 20
"""
WEAVE = """openapi: openapi.yaml
rules: ../rules.yaml
resources:
  /claims:
    state: status
    actions:
      decline: { from: open, to: declined, set: { note: reason, slip: aside } }
      pay: { from: open, to: paid, set: { slip: slip } }
    hooks: { usecase.beforeDecline: wellFounded }
    ruleBindings:
      wellFounded:
        rule: wellFounded
        inputs: { amount: stored.amount, reason: input.reason }
        refusal: { property: reason, message: A claim of 1000 or more needs a reason of 20 characters }
        checks:
          - { stored: { amount: 1000 }, input: { reason: Too much }, allowed: false }
          - { stored: { amount: 999.99 }, input: { reason: Too much }, allowed: true, outputs: {} }
"""
CHECKS = WEAVE[WEAVE.index("        checks:"):]
WITHOUT_CHECKS = WEAVE.replace(CHECKS, "")
READS_SLIP = WITHOUT_CHECKS.replace("input.reason }", "stored.slip }")
NEEDS_SLIP = CONTRACT.replace("[id, amount, status]", "[id, amount, status, slip]")
OPTIONAL_BODY = """      requestBody:
        content:"""
NEEDS_BODY = NEEDS_SLIP.replace(OPTIONAL_BODY, OPTIONAL_BODY.replace("requestBody:", "requestBody:\n        required: true"))
AFTER_PAY = READS_SLIP.replace(", slip: aside }", " }").replace(
    "from: open, to: declined", "from: paid, to: declined")
assert NEEDS_BODY != NEEDS_SLIP and AFTER_PAY != READS_SLIP
ASIDE = ", aside: { type: string }"
assert ASIDE in CONTRACT

FILLING = NEEDS_BODY.replace(ASIDE, "")
SLIP = "slip: { type: string, readOnly: true }"
GIVEN_SLIP = "{ slip: { type: string } }"
SCHEMAS = "  schemas:\n"
assert all(FILLING.count(one) == 1 for one in (SLIP, GIVEN_SLIP, SCHEMAS))
NULL_SLIP = (FILLING.replace(SLIP, 'slip: { $ref: "#/components/schemas/Paper" }')
             .replace(GIVEN_SLIP, '{ slip: { $ref: "#/components/schemas/Given" } }')
             .replace(SCHEMAS, SCHEMAS + """    Paper: { $ref: "#/components/schemas/Text", readOnly: true }
    Text: { type: string }
    Given: { $ref: "#/components/schemas/Perhaps" }
    Perhaps: { type: [string, "null"] }
"""))
SHORT_SLIP = (FILLING.replace(SLIP, "slip: { type: string, readOnly: true, maxLength: 10 }")
              .replace(SCHEMAS, SCHEMAS + "    Short: { type: string, maxLength: 10 }\n"))
CLOSE_FROM = "pay: { from: open, to: paid, set: { slip: slip } }"
PUT = CONTRACT[CONTRACT.index("    put:"):CONTRACT.index("  /claims/{id}/decline:")]
WITHOUT_PUT = FILLING.replace(PUT, "").replace("status: { type: string, readOnly: true,", "status: { type: string,")
PAY = "  /claims/{id}/pay:"
BODY = '{ type: object, required: [last], properties: { last: { type: string } } }'
LATER = SHORT_SLIP.replace(GIVEN_SLIP, "{ slip: { type: string, maxLength: 10 } }").replace(PAY, """  /claims/{id}/close:
    parameters: [ { $ref: "#/components/parameters/id" } ]
    post:
      parameters: [ { $ref: "#/components/parameters/ifMatch" } ]
      requestBody: { required: true, content: { application/json: { schema: """ + BODY + """ } } }
      responses: { "200": { $ref: "#/components/responses/Claim" } }
""" + PAY).replace("[open, declined, paid]", "[open, declined, paid, closed]")
SHORT_RULES = RULES.replace("reason: string", 'reason: "openapi#/components/schemas/Short"')


def weave(old, new, text=WEAVE, contract=CONTRACT):
    assert old in text, old
    return contract, text.replace(old, new, 1)


def contract(old, new, text=WEAVE):
    assert old in CONTRACT, old
    return CONTRACT.replace(old, new, 1), text


def cases():
    hook = "usecase.beforeDecline: wellFounded"
    store = "store: { note: $ }\n        refusal: "
    return [
        ("decide", "a rule decides whether an action may run", (CONTRACT, WEAVE)),
        ("proposed", "a proposal before an action", weave("stored.amount", "proposed.amount")),
        ("unknown-input", "an input that the action does not take", weave("input.reason }", "input.nothing }")),
        ("optional-input", "an input that may be missing", weave("input.reason }", "input.aside }")),
        ("optional-body", "an input of a body that may be missing", (CONTRACT, WITHOUT_CHECKS.replace("beforeDecline", "beforePay").replace("input.reason", "input.slip").replace("property: reason", "property: slip"))),
        ("read-only-input", "an input that nobody can send", contract("reason: { type: string,", "reason: { readOnly: true, type: string,")),
        ("optional-stored", "a stored value that may be missing", weave("input.reason }", "stored.note }")),
        ("input-type", "an input of another type", weave("stored.amount", "input.reason")),
        ("store", "a rule on an action that stores", weave("refusal: ", store)),
        ("refusal-unknown", "a refusal at an input that is not there", weave("property: reason,", "property: reasons,")),
        ("refusal-plain", "a refusal at nothing", weave("property: reason, ", "")),
        ("refusal-create", "a refusal before a creation", (CONTRACT, WITHOUT_CHECKS.replace(hook, "usecase.beforeCreate: wellFounded").replace("stored.amount", "proposed.amount").replace("input.reason }", "context.reason }").replace("property: reason,", "property: amount,") + "context: { reason: none }\n")),
        ("refusal-read-only", "a refusal at a read-only property", (CONTRACT, WITHOUT_CHECKS.replace(hook, "usecase.beforeCreate: wellFounded").replace("stored.amount", "proposed.amount").replace("input.reason }", "context.reason }").replace("property: reason,", "property: note,") + "context: { reason: none }\n")),
        ("input-create", "an input of an action before a creation", weave(hook, "usecase.beforeCreate: wellFounded")),
        ("two-actions", "a rule before two actions of different inputs", weave(hook, hook + ", usecase.beforePay: wellFounded")),
        ("two-writes", "a rule before an action and before a creation", weave(hook, hook + ", usecase.beforeCreate: wellFounded")),
        ("after", "a rule after an action", weave(hook, "usecase.afterDecline: wellFounded")),
        ("no-action", "a rule before an action that does not exist", weave(hook, "usecase.beforeClose: wellFounded")),
        ("before-delete", "a rule before a deletion", weave(hook, "usecase.beforeDelete: wellFounded")),
        ("example-proposed", "an example with a proposal before an action", weave("stored: { amount: 1000 }, input:", "proposed:")),
        ("example-input", "an example with an input before a creation", (CONTRACT, WEAVE.replace(hook, "usecase.beforeCreate: wellFounded").replace("stored.amount", "proposed.amount").replace("input.reason }", "context.reason }").replace("property: reason, ", "") + "context: { reason: none }\n")),
        ("example-verdict", "an example with the wrong verdict", weave("allowed: false", "allowed: true, outputs: {}")),
        ("own-use-case", "a rule before an action of a use case of its own", weave("state: status", "usecase: own\n    state: status")),
        ("unused-input", "an input that nothing reads", weave(", slip: aside", "")),
        ("used-input", "an input that only the rule reads", weave("{ note: reason, slip: aside }", "{ note: aside }")),
        ("hook-uses-input", "an input that handwritten code may read", weave(", slip: aside", "", weave(hook, hook + ", usecase.afterDecline: own")[1])),
        ("never-filled", "a stored value that nothing fills", (NEEDS_SLIP, READS_SLIP)),
        ("default", "a default fills nothing", (NEEDS_SLIP.replace("slip: { type: string, readOnly: true }", "slip: { type: string, readOnly: true, default: none }"), READS_SLIP)),
        ("filled-before", "a stored value that an earlier action has set", (NEEDS_BODY.replace(ASIDE, ""), AFTER_PAY)),
        ("filled-writable", "a state that a client may write fills nothing", (NEEDS_BODY.replace(ASIDE, "").replace("status: { type: string, readOnly: true,", "status: { type: string,"), AFTER_PAY)),
        ("filled-first-state", "a state that no operation of a client can write", (WITHOUT_PUT, AFTER_PAY)),
        ("filled-later", "an action after the rule may set what the rule does not take", (LATER, AFTER_PAY.replace("../rules.yaml", "rules.yaml").replace(CLOSE_FROM, CLOSE_FROM + "\n      close: { from: declined, to: closed, set: { slip: last } }"), SHORT_RULES)),
        ("filled-again", "an action that leads back may not set what the rule does not take", (LATER, AFTER_PAY.replace("../rules.yaml", "rules.yaml").replace(CLOSE_FROM, CLOSE_FROM + "\n      close: { from: declined, to: paid, set: { slip: last } }"), SHORT_RULES)),
        ("filled-null", "a stored value set by an input that may be null, behind two references", (NULL_SLIP, AFTER_PAY)),
        ("filled-longer", "a stored value set by an input without the bound of the rule", (SHORT_SLIP, AFTER_PAY.replace("../rules.yaml", "rules.yaml"), SHORT_RULES)),
        ("filled-sometimes", "a stored value that only one of two ways sets", (NEEDS_BODY.replace(ASIDE, ""), AFTER_PAY.replace("from: paid, to: declined", "from: [paid, open], to: declined"))),
        ("filled-optional", "a stored value set by an input of an optional body", (NEEDS_SLIP.replace(ASIDE, ""), AFTER_PAY)),
        ("filled-handwritten", "handwritten code may fill what nothing else does", (NEEDS_SLIP, READS_SLIP.replace(hook, hook + ", usecase.afterCreate: own"))),
        ("filled-own-driving", "a driving part of its own may fill what nothing else does", (NEEDS_SLIP, READS_SLIP.replace("state: status", "driving: own\n    state: status"))),
    ]


def main():
    FIXTURES.mkdir(parents=True, exist_ok=True)
    (FIXTURES / "rules.yaml").write_text(RULES, encoding="utf-8")
    entries = []
    for name, label, (openapi, text, *rules) in cases():
        folder = FIXTURES / name
        folder.mkdir(exist_ok=True)
        (folder / "openapi.yaml").write_text(openapi, encoding="utf-8")
        (folder / "weave.yaml").write_text(text, encoding="utf-8")
        for own in rules:
            (folder / "rules.yaml").write_text(own, encoding="utf-8")
        entries.append({"name": f"{PREFIX}{name}: {label}",
                        "input": {"weave": f"conformance/declarations/fixtures/action/{name}/weave.yaml"},
                        "answer": f"answers/action-{name}.json"})
    document = json.loads(CASES.read_text(encoding="utf-8"))
    document["cases"] = [case for case in document["cases"] if not case["name"].startswith(PREFIX)] + entries
    CASES.write_text(json.dumps(document, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
    print(len(entries), "cases of rules before an action")


if __name__ == "__main__":
    main()
