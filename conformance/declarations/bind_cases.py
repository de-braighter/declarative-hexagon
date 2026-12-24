"""Writes the cases of BIND.md: one weave file per case under fixtures/bind/, and their entries in cases.json.

Each case changes one thing of a binding that fits, so that it reaches one check of Java's Rules.bind. Java answers
every case (DeclarationsCasesTest with -Dconformance.write=true); the cases state no answer of their own.
"""
import copy
import json
from pathlib import Path

HERE = Path(__file__).resolve().parent
FIXTURES = HERE / "fixtures" / "bind"
CASES = HERE / "cases.json"
PREFIX = "bind: "
BASE = "../base/"
VERSIONED = "../../../../../example/versioned-renewal/"

FITTING = {"rule": "short", "inputs": {"months": "proposed.months"}}
STORING = {"rule": "verdict", "inputs": {"months": "proposed.months"}, "allow": "allowed",
           "store": {"total": "total", "label": "label"}}


def weave(bindings, hooks=None, resource=None, top=None):
    """A weave file of the base contract with the bindings on beforeCreate and beforeUpdate, unless hooks say."""
    hooks = hooks if hooks is not None else {"usecase.beforeCreate": next(iter(bindings), "none")}
    item = {"hooks": hooks, "ruleBindings": bindings, **(resource or {})}
    text = {"openapi": BASE + "openapi.yaml", "rules": BASE + "rules.yaml", "compositions": BASE + "compositions.yaml",
            "context": {"day": 99, "limit": 24, "word": "A", "record": {"a": 1}, "missing": None},
            "resources": {"/items": item}}
    text.update(top or {})
    return {key: value for key, value in text.items() if value is not None}


def one(binding, **options):
    return weave({"check": binding}, **options)


def changed(binding, **members):
    result = copy.deepcopy(binding)
    for name, value in members.items():
        if value is None:
            result.pop(name, None)
        else:
            result[name] = value
    return result


def hook_cases():
    return [
        ("a rule binding that fits", one(FITTING)),
        ("a hook that names a rule without a binding", weave({}, hooks={"usecase.beforeCreate": "short"})),
        ("a hook that names a composition without a binding", weave({}, hooks={"usecase.beforeCreate": "judged"})),
        ("a binding that no hook names", weave({"check": FITTING}, hooks={"usecase.beforeCreate": "other"})),
        ("a binding on a point of the driven part", one(FITTING, hooks={"driven.beforeCreate": "check"})),
        ("a binding on beforeCreate and beforeUpdate",
         one(FITTING, hooks={"usecase.beforeCreate": "check", "usecase.beforeUpdate": "check"})),
        ("two bindings, the second does not fit",
         weave({"first": FITTING, "second": changed(FITTING, rule="unknown")},
               hooks={"usecase.beforeCreate": "first", "usecase.beforeUpdate": "second"})),
    ]


def selection_cases():
    return [
        ("an unknown rule", one(changed(FITTING, rule="unknown"))),
        ("an unknown composition", one(changed(FITTING, rule=None, composition="unknown"))),
        ("a composition", one(changed(FITTING, rule=None, composition="judged", allow="allowed"))),
        ("a selector without pins", one(changed(FITTING, rule=None, selector="short"))),
        ("an allow path to an integer", one(changed(STORING, allow="total"))),
        ("an allow path to a member that is not there", one(changed(STORING, allow="nothing"))),
        ("an allow path below a scalar", one(changed(STORING, allow="allowed.deeper"))),
        ("an allow of the root of a record", one(changed(STORING, allow="$"))),
        ("a rule of no Boolean without allow or store", one(changed(FITTING, rule="doubled"))),
        ("a store without allow", one(changed(STORING, allow=None))),
        ("inputs that miss one", one(changed(FITTING, rule="combined"))),
        ("inputs with one too many", one(changed(FITTING, inputs={"months": "proposed.months", "flag": "proposed.flag"}))),
    ]


def source_cases():
    by = lambda source, rule="short", name="months": one(changed(FITTING, rule=rule, inputs={name: source}))
    return [
        ("a context source", by("context.limit")),
        ("an unknown context source", by("context.unknown")),
        ("a context source of a record", by("context.record")),
        ("a context source of null", by("context.missing")),
        ("a context source of a text for an integer", by("context.word")),
        ("a context source of a text for an enumeration", by("context.word", "named", "kind")),
        ("a source of a property that is not there", by("proposed.unknown")),
        ("a proposed source that may be null", by("proposed.nick", "titled", "title")),
        ("a proposed source that is read-only", by("proposed.total")),
        ("a stored source that is write-only", one(changed(FITTING, inputs={"months": "stored.secret"}),
                                                     hooks={"usecase.beforeUpdate": "check"})),
        ("a stored source on beforeUpdate", one(changed(FITTING, inputs={"months": "stored.months"}),
                                                  hooks={"usecase.beforeUpdate": "check"})),
        ("a stored source on beforeCreate", by("stored.months")),
        ("a stored source with a driven read hook", one(changed(FITTING, inputs={"months": "stored.months"}),
                                                          hooks={"usecase.beforeUpdate": "check",
                                                                 "driven.beforeRead": "reader"})),
        ("a source that is not required", by("proposed.loose")),
        ("a source of a text for an integer", by("proposed.title")),
        ("a source of an integer for a number", by("proposed.months", "priced", "price")),
        ("a source of a number for an integer", by("proposed.price")),
        ("a source of a Boolean", by("proposed.flag", "flagged", "flag")),
        ("a source wider than the rule's bounds", by("proposed.wide", "bounded")),
        ("a source within the rule's bounds", by("proposed.months", "bounded")),
        ("a source of a text for an enumeration", by("proposed.title", "named", "kind")),
        ("a source of an enumeration", by("proposed.kind", "named", "kind")),
    ]


def logic(document, inputs):
    return {"jsonLogic": BASE + document, "inputs": inputs}


def logic_cases():
    by = lambda source: one(changed(FITTING, rule="flagged", inputs={"flag": source}))
    return [
        ("a JsonLogic source", by(logic("logic.json", {"months": "proposed.months"}))),
        ("a JsonLogic source of a document that is not there", by(logic("absent.json", {"months": "proposed.months"}))),
        ("a JsonLogic source of a broken document", by(logic("broken-logic.json", {"months": "proposed.months"}))),
        ("a JsonLogic source of an unknown property", by(logic("logic.json", {"months": "proposed.unknown"}))),
        ("a JsonLogic source of an unknown context fact", by(logic("logic.json", {"months": "context.unknown"}))),
        ("a JsonLogic source of a context fact", by(logic("logic.json", {"months": "context.limit"}))),
        ("a JsonLogic source of a context text", by(logic("logic.json", {"months": "context.word"}))),
        ("a JsonLogic source of a context record", by(logic("logic.json", {"months": "context.record"}))),
        ("a JsonLogic source of a stored property", one(changed(FITTING, rule="flagged", inputs={
            "flag": logic("logic.json", {"months": "stored.months"})}), hooks={"usecase.beforeUpdate": "check"})),
        ("a JsonLogic source for an integer input", one(changed(FITTING, inputs={
            "months": logic("logic.json", {"months": "proposed.months"})}))),
    ]


def output_cases():
    by = lambda store, rule="verdict": one(changed(STORING, rule=rule, store=store))
    return [
        ("outputs that fit", by({"total": "total", "label": "label"})),
        ("an output into id", by({"id": "label", "total": "total"})),
        ("an output into the state", one(changed(STORING, store={"state": "label", "total": "total"}),
                                          resource={"state": "state"})),
        ("an output into a writable property", by({"months": "total", "total": "total"})),
        ("an output into a property that is not there", by({"unknown": "total", "total": "total"})),
        ("an output into a property both read-only and write-only", by({"written": "total", "total": "total"})),
        ("an output into an enumeration of a text and a number", by({"mixed": "label", "total": "total"})),
        ("an output of an integer into a text", by({"note": "total", "total": "total"})),
        ("an output of a label into a narrower enumeration", by({"narrowLabel": "label", "total": "total"})),
        ("an output into an int32", by({"small": "total", "total": "total"})),
        ("an output of a path that is not there", by({"total": "nothing"})),
        ("an output of the root of a record", by({"total": "$"})),
        ("a required output that create does not give", one(changed(STORING, store={"label": "label"}))),
        ("outputs with a driven read hook", one(STORING, hooks={"usecase.beforeCreate": "check",
                                                               "driven.afterRead": "reader"})),
        ("an action that sets an output of a rule", weave({"check": STORING}, resource={
            "state": "state", "actions": {"close": {"from": "A", "to": "B", "set": {"total": "total"}}}})),
    ]


def example_cases():
    approved = {"proposed": {"months": 12}, "allowed": True}
    rejected = {"proposed": {"months": 30}, "allowed": False}
    stored = {"proposed": {"months": 12}, "allowed": True, "outputs": {"total": 24, "label": "A"}}
    by = lambda checks, binding=FITTING: one(changed(binding, checks=checks))
    return [
        ("examples that hold", by([approved, rejected])),
        ("an example approved where it expects a rejection", by([dict(approved, allowed=False)])),
        ("an example rejected where it expects an approval", by([dict(rejected, allowed=True)])),
        ("an example rejected with outputs", by([dict(rejected, outputs={"total": 60})], STORING)),
        ("an example without the proposed input", by([{"proposed": {}, "allowed": True}])),
        ("an example of a text for an integer", by([{"proposed": {"months": "twelve"}, "allowed": True}])),
        ("an example of a fraction for an integer", by([{"proposed": {"months": 12.5}, "allowed": True}])),
        ("an example with its outputs", by([stored], STORING)),
        ("an example with an output fewer", by([dict(stored, outputs={"total": 24})], STORING)),
        ("an example with an output too many", by([dict(stored, outputs={"total": 24, "label": "A", "x": 1})], STORING)),
        ("an example with a wrong output", by([dict(stored, outputs={"total": 25, "label": "A"})], STORING)),
        ("an example with an output of the wrong kind", by([dict(stored, outputs={"total": "24", "label": "A"})],
                                                           STORING)),
        ("an example with an output of a record", by([dict(stored, outputs={"total": {"a": 1}, "label": "A"})],
                                                     STORING)),
        ("an example with an output of 24.0", by([dict(stored, outputs={"total": 24.0, "label": "A"})], STORING)),
        ("the second example fails", by([approved, dict(approved, allowed=False)])),
        ("an example of a stored input", one(changed(FITTING, inputs={"months": "stored.months"}, checks=[
            {"proposed": {}, "stored": {"months": 12}, "allowed": True}]), hooks={"usecase.beforeUpdate": "check"})),
        ("an example without the stored item", one(changed(FITTING, inputs={"months": "stored.months"}, checks=[
            {"proposed": {"months": 12}, "allowed": True}]), hooks={"usecase.beforeUpdate": "check"})),
        ("an example of a JsonLogic source", one(changed(FITTING, rule="flagged", inputs={
            "flag": logic("logic.json", {"months": "proposed.months"})}, checks=[approved, rejected]))),
        ("an example whose guard fails", by([{"proposed": {"months": -1}, "allowed": True}],
                                            changed(FITTING, rule="bounded"))),
        ("an example of an output with a fraction", one(changed(STORING, rule="halved", allow=None,
                                                                 store={"total": "$"}, checks=[
            {"proposed": {"months": 3}, "allowed": True, "outputs": {"total": 1}}]))),
    ]


def versioned(binding, **top):
    item = {"hooks": {"usecase.beforeCreate": "check"}, "ruleBindings": {"check": binding}}
    return {"openapi": VERSIONED + "openapi.yaml", "rules": VERSIONED + "rules.yaml", "pins": VERSIONED + "pins.json",
            "context": {"day": 99}, "resources": {"/contracts": item}, **top}


def versioned_cases():
    selected = {"selector": "newAgreement", "inputs": {"day": "context.day", "months": "proposed.months",
                                                       "pause": "proposed.pause"}}
    example = {"proposed": {"months": 12, "pause": 0}, "allowed": True}
    return [
        ("a versioned binding", versioned(selected)),
        ("a versioned binding with allow: allowed", versioned(dict(selected, allow="allowed"))),
        ("a versioned binding with another allow", versioned(dict(selected, allow="version"))),
        ("an unknown selector", versioned(dict(selected, selector="unknown"))),
        ("a selector that is a version", versioned(dict(selected, selector="V1"))),
        ("a versioned binding with its example", versioned(dict(selected, checks=[example]))),
        ("a versioned binding with an archive and its example",
         versioned(dict(selected, checks=[example]), archive="archive")),
        ("a versioned binding that stores its evidence",
         versioned(dict(selected, store={"lastEvidence": "evidence", "agreedVersion": "version",
                                         "lastRelease": "release"}), archive="archive")),
        ("a versioned binding that stores evidence without an archive",
         versioned(dict(selected, store={"lastEvidence": "evidence", "agreedVersion": "version",
                                         "lastRelease": "release"}))),
    ]


def compile_cases():
    return [
        ("compositions without rules", one(FITTING, top={"rules": None})),
        ("a rules file that is not there", one(FITTING, top={"rules": BASE + "absent.yaml"})),
        ("a rules file that does not compile", one(FITTING, top={"rules": BASE + "logic.json"})),
    ]


def all_cases():
    return (hook_cases() + selection_cases() + source_cases() + logic_cases() + output_cases() + example_cases()
            + versioned_cases() + compile_cases())


def main():
    cases = all_cases()
    entries = []
    for index, (label, text) in enumerate(cases, start=1):
        folder = FIXTURES / f"b{index:03d}"
        folder.mkdir(parents=True, exist_ok=True)
        (folder / "weave.yaml").write_text(json.dumps(text, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
        entries.append({"name": PREFIX + label, "input": {"weave": f"conformance/declarations/fixtures/bind/b{index:03d}/weave.yaml"},
                        "answer": f"answers/bind-b{index:03d}.json"})
    document = json.loads(CASES.read_text(encoding="utf-8"))
    kept = [case for case in document["cases"] if not case["name"].startswith(PREFIX)]
    document["cases"] = kept + entries
    CASES.write_text(json.dumps(document, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
    print(len(entries), "bind cases")


if __name__ == "__main__":
    main()
