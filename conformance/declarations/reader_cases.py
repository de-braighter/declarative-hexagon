"""Writes the cases of READER.md: weave files and contracts whose keys or numbers the Java build reads in a way
of its own, under fixtures/reader/, and their entries in cases.json. Java answers every case
(DeclarationsCasesTest with -Dconformance.write=true); the cases state no answer of their own.
"""
import json
from pathlib import Path

HERE = Path(__file__).resolve().parent
FIXTURES = HERE / "fixtures" / "reader"
CASES = HERE / "cases.json"
PREFIX = "reader: "
BASE_CONTRACT = (HERE / "fixtures" / "bind" / "base" / "openapi.yaml").read_text(encoding="utf-8")

CONTEXT = "  day: 99\n  limit: {limit}\n  word: A\n"
WEAVE = """openapi: {openapi}
rules: ../../bind/base/rules.yaml
context:
{context}resources:
  /items:
    hooks:
{hooks}    ruleBindings:
      check:
{binding}"""
FITTING = "        rule: short\n        inputs: {{ months: {source} }}\n"
STORING = "        rule: verdict\n        inputs: {{ months: proposed.months }}\n        allow: allowed\n        store: {store}\n"
HOOK = "      usecase.beforeCreate: check\n"


def weave(binding, hooks=HOOK, limit="24", contract=None):
    openapi = "openapi.yaml" if contract is not None else "../../bind/base/openapi.yaml"
    text = WEAVE.format(openapi=openapi, context=CONTEXT.format(limit=limit), hooks=hooks, binding=binding)
    return text, contract


def contract(old, new):
    assert old in BASE_CONTRACT, old
    return BASE_CONTRACT.replace(old, new, 1)


ID = "id: { type: string, readOnly: true }"
MONTHS = "months: { type: integer, minimum: 1, maximum: 48 }"


def cases():
    fitting = FITTING.format(source="proposed.months")
    return [
        ("int-keys", "names that look like integers are judged in the order of the file",
         weave(STORING.format(store='{ "2": total, "1": label }'))),
        ("proto-hook", "a hook named __proto__ is a hook like any other",
         weave(fitting, hooks=HOOK + "      __proto__: check\n")),
        ("proto-store", "a property named __proto__ is a property like any other",
         weave(STORING.format(store="{ __proto__: total }"))),
        ("readonly-decimal", "readOnly: 1.0 is no true, as a decimal is never true",
         weave(fitting, contract=contract(ID, "id: { type: string, readOnly: 1.0 }"))),
        ("readonly-integer", "readOnly: 1 is true, as a whole number other than 0",
         weave(fitting, contract=contract(ID, "id: { type: string, readOnly: 1 }"))),
        ("context-decimal", "a context fact 24.0 is a decimal, not an integer",
         weave(FITTING.format(source="context.limit"), limit="24.0")),
        ("context-precise", "a context fact of 24.000000000000000001 is no whole number",
         weave(FITTING.format(source="context.limit"), limit="24.000000000000000001")),
        ("context-huge", "a context fact of 20 digits keeps every digit",
         weave(FITTING.format(source="context.limit"), limit="12345678901234567890")),
    ]


TASKS = (HERE.parent.parent / "example" / "tasks" / "openapi.yaml").read_text(encoding="utf-8")
STATES = "status: { type: string, readOnly: true, enum: [open, done], default: open }"


def states_case():
    assert STATES in TASKS
    openapi = TASKS.replace(STATES, "status: { type: string, readOnly: true, enum: [1.0, 2.50], default: '1.0' }")
    text = 'openapi: openapi.yaml\nresources:\n  /tasks:\n    state: status\n    actions: { finish: { from: "1.0", to: "2.50" } }\n'
    return ("enum-decimal", "states written as decimals keep the text Java gives them", (text, openapi))


# Fixtures written by hand, from the review of the change: what each one shows.
STATIC = {
    "alias-propname": "a property named by an alias keeps the anchor's text",
    "alias-key": "a key written as 100.0 in a file with aliases is named 1E+2",
    "alias-readonly": "readOnly by an alias to 1.0 is no true",
    "alias-readonly-int": "readOnly by an alias to 1 is true",
    "enum-compare": "enum [1.0] and enum [1] differ, as JsonNode.equals tells a decimal from a whole number",
    "enum-compare-same": "enum [1.0] and enum [1.00] are the same",
    "hide-e3": "e3 is a text, not a number",
    "hide-plain": "a plain text in hide",
    "param-name": "a parameter named 100.0 is named 1E+2",
    "param-name-path": "a path parameter named 100.0 is named 1E+2",
    "security-roles": "roles written as decimals",
    "title-decimal": "a title 100.0 is the text 1E+2",
    "title-e": "a title E10 is a text",
    "bounded-plain": "a bound of 48 fits a rule input of at most 48",
    "bounded-precise": "a bound of 48.00000000000000001 is more than 48",
    "check-decimal": "an example value of 24.0",
    "check-huge": "an example value of 20 digits",
    "check-precise": "an example value of 24.000000000000000001 is no whole number",
    "logic-context-decimal": "a JsonLogic context fact of 24.0",
    "logic-context-int": "a JsonLogic context fact of 24",
    "minlength-decimal": "a minLength written as a decimal",
    "store-proto-order": "a property named __proto__ among others, in the order of the file",
    "sexagesimal": "a float in base 60 such as 1:30.5 refuses the file",
}


def static_cases():
    return [(name, label, None) for name, label in STATIC.items()]


def main():
    entries = []
    for name, label, written in cases() + [states_case()] + static_cases():
        folder = FIXTURES / name
        folder.mkdir(parents=True, exist_ok=True)
        if written is not None:
            text, openapi = written
            (folder / "weave.yaml").write_text(text, encoding="utf-8")
            if openapi is not None:
                (folder / "openapi.yaml").write_text(openapi, encoding="utf-8")
        entries.append({"name": f"{PREFIX}{name}: {label}",
                        "input": {"weave": f"conformance/declarations/fixtures/reader/{name}/weave.yaml"},
                        "answer": f"answers/reader-{name}.json"})
    document = json.loads(CASES.read_text(encoding="utf-8"))
    document["cases"] = [case for case in document["cases"] if not case["name"].startswith(PREFIX)] + entries
    CASES.write_text(json.dumps(document, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
    print(len(entries), "reader cases")


if __name__ == "__main__":
    main()
