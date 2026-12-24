"""The cases of BIND.md, Amendment 1: the checks of Rules.bind that the blind review found unreached by bind_cases.py.

The cases of the extra contract read fixtures/bind/extra/, so that the base contract and its answers stay unchanged.
"""
from bind_cases import FITTING, STORING, changed, logic, one, versioned, weave

EXTRA = "../extra/"
SELECTED = {"selector": "newAgreement", "inputs": {"day": "context.day", "months": "proposed.months",
                                                   "pause": "proposed.pause"}}


def extra(binding, hooks=None):
    """One binding against the extra contract and its rules, without compositions."""
    return one(binding, hooks=hooks, top={"openapi": EXTRA + "openapi.yaml", "rules": EXTRA + "rules.yaml",
                                          "compositions": None})


def on_update(binding, **options):
    return one(binding, hooks={"usecase.beforeUpdate": "check"}, **options)


def stored(name, rule="short", input_name="months"):
    return changed(FITTING, rule=rule, inputs={input_name: "stored." + name})


def judged_logic(document, source="proposed.months"):
    return changed(FITTING, rule="flagged", inputs={"flag": logic(document, {"months": source})})


def hook_cases():
    return [
        ("a hook without a binding and a binding without a hook",
         weave({"check": FITTING}, hooks={"usecase.beforeCreate": "short"})),
        ("a binding on a point of the use case and one of the driven part",
         one(FITTING, hooks={"usecase.beforeCreate": "check", "driven.beforeCreate": "check"})),
        ("two bindings that both fail",
         weave({"first": changed(FITTING, rule="unknown"), "second": changed(FITTING, rule="other")},
               hooks={"usecase.beforeCreate": "first", "usecase.beforeUpdate": "second"})),
        ("a stored source with a use case of its own", on_update(stored("months"), resource={"usecase": "own"})),
        ("a stored source on beforeCreate and beforeUpdate",
         one(stored("months"), hooks={"usecase.beforeCreate": "check", "usecase.beforeUpdate": "check"})),
        ("a stored source with a driven afterRead hook",
         one(stored("months"), hooks={"usecase.beforeUpdate": "check", "driven.afterRead": "reader"})),
        ("a JsonLogic source of a stored property on beforeCreate",
         one(judged_logic(BASE_LOGIC, "stored.months"))),
        ("outputs with a use case of its own", one(STORING, resource={"usecase": "own"})),
        ("outputs with a driven beforeRead hook",
         one(STORING, hooks={"usecase.beforeCreate": "check", "driven.beforeRead": "reader"})),
        ("required outputs that only update gives", on_update(STORING)),
        ("create gives one required output, update the other",
         weave({"first": changed(STORING, store={"label": "label"}), "second": changed(STORING, store={"total": "total"})},
               hooks={"usecase.beforeCreate": "first", "usecase.beforeUpdate": "second"})),
        ("a wrong allow and wrong inputs", one(changed(FITTING, rule="doubled", inputs={}))),
        ("a wrong source and a wrong output",
         one(changed(STORING, inputs={"months": "proposed.title"}, store={"id": "label"}))),
    ]


BASE_LOGIC = "logic.json"


def by(source, rule="short", name="months", context=None):
    top = {"context": context} if context is not None else None
    return one(changed(FITTING, rule=rule, inputs={name: source}), top=top)


def source_cases():
    return [
        ("a context source above the rule's bounds", by("context.day", "bounded")),
        ("a context source outside an enumeration", by("context.word", "named", "kind", {"word": "C"})),
        ("a context source of a number for a Boolean", by("context.limit", "flagged", "flag")),
        ("a context source of a number for a text", by("context.limit", "titled", "title")),
        ("a context source of a fraction for an integer", by("context.ratio", context={"ratio": 2.5})),
        ("a context source of a Boolean", by("context.yes", "flagged", "flag", {"yes": True})),
        ("a proposed source that is write-only", by("proposed.secret")),
        ("a stored source that is read-only", on_update(stored("total"))),
        ("a stored source that is not required", on_update(stored("loose"))),
        ("a source of a number for a number", by("proposed.price", "priced", "price")),
        ("a source without the rule's bounds", on_update(stored("total", "bounded"))),
        ("a JsonLogic source of a context fraction",
         one(changed(judged_logic(BASE_LOGIC, "context.ratio"), checks=[{"proposed": {}, "allowed": True}]),
             top={"context": {"ratio": 2.5}})),
        ("a JsonLogic source of a context Boolean",
         one(judged_logic(BASE_LOGIC, "context.yes"), top={"context": {"yes": True}})),
        ("a JsonLogic source of a property of a union type", one(judged_logic(BASE_LOGIC, "proposed.nick"))),
        ("a JsonLogic source of a property of two kinds", one(judged_logic(BASE_LOGIC, "proposed.mixed"))),
        ("a JsonLogic source of a read-only property", one(judged_logic(BASE_LOGIC, "proposed.total"))),
    ]


def output_cases():
    return [
        ("an output into a property named state without a state",
         one(changed(STORING, store={"state": "label", "total": "total", "label": "label"}))),
        ("an output of a label into a text", one(changed(STORING, store={"note": "label", "total": "total", "label": "label"}))),
        ("an example whose output exceeds an int32",
         extra(changed(STORING, rule="doubled", allow=None, store={"small": "$"},
                       checks=[{"proposed": {"months": 2000000000}, "allowed": True,
                                "outputs": {"small": 4000000000}}]))),
        ("pins without rules", {key: value for key, value in versioned(SELECTED).items() if key != "rules"}),
    ]


def extra_cases():
    to = lambda store: changed(STORING, rule="doubled", allow=None, store=store)
    return [
        ("a source that is nullable", extra(changed(FITTING, rule="lengthy", inputs={"title": "proposed.nullableTitle"}))),
        ("a source above an exclusive minimum", extra(changed(FITTING, rule="bounded", inputs={"months": "proposed.positive"}))),
        ("a source of other lengths than the rule's", extra(changed(FITTING, rule="lengthy", inputs={"title": "proposed.title"}))),
        ("a source within the rule's lengths", extra(changed(FITTING, rule="lengthy", inputs={"title": "proposed.shortTitle"}))),
        ("an enumeration wider than the rule's", extra(changed(FITTING, rule="choosy", inputs={"kind": "proposed.kind"}))),
        ("an enumeration as narrow as the rule's", extra(changed(FITTING, rule="choosy", inputs={"kind": "proposed.narrowKind"}))),
        ("a record input", extra(changed(FITTING, rule="whole", inputs={"verdict": "proposed.title"}))),
        ("a rule without returns", extra(changed(FITTING, rule="plain"))),
        ("a result path that may be null", extra(changed(STORING, rule="maybe"))),
        ("an output of an integer into a number", extra(to({"ratio": "$"}))),
        ("an output of a fraction into a number",
         extra(changed(STORING, rule="halved", allow=None, store={"ratio": "$"},
                       checks=[{"proposed": {"months": 1}, "allowed": True,
                                "outputs": {"ratio": 0.3333333333}}]))),
        ("an output into an integer that may be null", extra(to({"maybeTotal": "$"}))),
        ("an output into a record", extra(to({"record": "$"}))),
        ("an output into a list", extra(to({"list": "$"}))),
        ("an output into an int64", extra(to({"long": "$"}))),
        ("an output into a date", extra(changed(STORING, rule="text", allow=None, store={"day": "$"}))),
        ("an output into a text of a pattern", extra(changed(STORING, rule="text", allow=None, store={"coded": "$"}))),
        ("a JsonLogic document with a byte order mark", extra(judged_logic(EXTRA_PATH + "bom-logic.json"))),
        ("a JsonLogic document of an unknown operator", extra(judged_logic(EXTRA_PATH + "log-logic.json"))),
        ("a JsonLogic document with data after its value", extra(judged_logic(EXTRA_PATH + "two-logic.json"))),
        ("a JsonLogic document that is not UTF-8", extra(judged_logic(EXTRA_PATH + "latin1-logic.json"))),
    ]


EXTRA_PATH = "../extra/"


def finding_cases():
    """The cases of BIND.md, Amendment 2: what the run on the frozen cases found."""
    return [("a rules file with a byte order mark", one(FITTING, top={"rules": EXTRA + "bom-rules.yaml"}))]


def review(binding, hooks=None):
    """One binding against the contract of the code review, whose bounds Jackson reads in ways of its own."""
    return one(binding, hooks=hooks, top={"openapi": "../review/openapi.yaml", "rules": EXTRA + "rules.yaml",
                                          "compositions": None})


def review_cases():
    """The cases of BIND.md, Amendment 3: what the code review of the change found."""
    titled = lambda name: review(changed(FITTING, rule="lengthy", inputs={"title": "proposed." + name}))
    return [
        ("a maximum length beyond 32 bits", titled("wrapTitle")),
        ("a maximum length written as a text", titled("textTitle")),
        ("a minimum length written as true", titled("trueTitle")),
        ("a binding named by an empty text on beforeUpdate",
         weave({"": changed(STORING, store={"total": "total", "label": "label"})},
               hooks={"usecase.beforeUpdate": ""})),
        ("two outputs that do not fit, in the order of the file",
         one(changed(STORING, store={"months": "total", "id": "label", "total": "total", "label": "label"}))),
    ]


def more_cases():
    return hook_cases() + source_cases() + output_cases() + extra_cases() + finding_cases() + review_cases()
