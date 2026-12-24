"""The cases of the laws K5 and K6 of COMPOSITIONS.md: refused graphs and refused facts, each with its control.

Each refusal changes one thing of a valid composition, its control. The control is a line of its own with the
oracle's answer, so a build that refuses the control for another reason is found.
"""
import copy
from composition_cases import NAME, line
from composition_graphs import rule, sum_of, term

COMPILE = {"invalid": "compile"}
EVALUATE = {"invalid": "evaluate"}


def base(chance):
    """A valid chain: a reads f0 and f1, b reads a and f1, the root c reads b and f0."""
    kind = chance.choice(["integer", "number"])
    rules = [
        rule("a", [("f0", "integer"), ("f1", "integer")], sum_of([term("f0", 2), term("f1", 1)], 1), kind),
        rule("b", [("a", kind), ("f1", "integer")], sum_of([term("a", 1), term("f1", -1)], 0), "number"),
        rule("c", [("b", "number"), ("f0", "integer")], sum_of([term("b", 3), term("f0", 1)], -2), None),
    ]
    facts = {"f0": chance.randint(-6, 6), "f1": chance.randint(-6, 6)}
    return rules, ["f0", "f1"], facts


def other_kind(kind):
    return "number" if kind == "integer" else "integer"


def without_rule(rules, inputs):
    return rules[1:], inputs, None


def ambiguous(rules, inputs):
    return rules, inputs + ["a"], None


def cycle(rules, inputs):
    changed = copy.deepcopy(rules)
    changed[0]["inputs"].append(("b", "number"))
    return changed, inputs, None


def self_cycle(rules, inputs):
    changed = copy.deepcopy(rules)
    changed[1]["inputs"].append(("b", "number"))
    return changed, inputs, None


def unused(rules, inputs):
    return rules, inputs + ["f9"], None


def duplicate(rules, inputs):
    return rules, inputs + [inputs[0]], None


def kind_mismatch(rules, inputs):
    changed = copy.deepcopy(rules)
    changed[1]["inputs"][0] = ("a", other_kind(changed[0]["returns"]))
    return changed, inputs, None


def undeclared_return(rules, inputs):
    changed = copy.deepcopy(rules)
    changed[0]["returns"] = None
    return changed, inputs, None


def fact_kinds_differ(rules, inputs):
    changed = copy.deepcopy(rules)
    changed[1]["inputs"][1] = ("f1", "number")
    return changed, inputs, None


def text_of(name, root, inputs, extra=""):
    return f"{name}:\n  root: {root}\n  inputs: [{', '.join(inputs)}]\n{extra}"


def unknown_root(rules, inputs):
    return rules, inputs, text_of(NAME, "missing", inputs)


def extra_key(rules, inputs):
    return rules, inputs, text_of(NAME, "c", inputs, "  title: x\n")


def missing_inputs(rules, inputs):
    return rules, inputs, f"{NAME}:\n  root: c\n"


def bad_name(rules, inputs):
    return rules, inputs, text_of("1c", "c", inputs)


def bad_input_name(rules, inputs):
    return rules, inputs + ["f-9"], None


def scalar_inputs(rules, inputs):
    return rules, inputs, f"{NAME}:\n  root: c\n  inputs: f0\n"


def empty_document(rules, inputs):
    return rules, inputs, "{}\n"


def twice(rules, inputs):
    return rules, inputs, text_of(NAME, "c", inputs) + text_of(NAME, "c", inputs)


REFUSALS = [
    ("an input that is neither a fact nor a rule", without_rule),
    ("a fact named as a rule", ambiguous),
    ("a cycle of two rules", cycle),
    ("a rule that reads itself", self_cycle),
    ("a fact that no rule reads", unused),
    ("a fact named twice", duplicate),
    ("a result read as the other kind of number", kind_mismatch),
    ("a dependency without a declared return", undeclared_return),
    ("one fact read as two kinds", fact_kinds_differ),
    ("a root that is no rule", unknown_root),
    ("a member besides root and inputs", extra_key),
    ("a composition without inputs", missing_inputs),
    ("a composition name that is no name", bad_name),
    ("an input name that is no name", bad_input_name),
    ("inputs that are no list", scalar_inputs),
    ("a document of no compositions", empty_document),
    ("a composition named twice", twice),
]


def linking(chance, rounds=8):
    """K5: each refusal of the linker, at compile, beside its control."""
    rows = []
    for index in range(rounds):
        rules, inputs, facts = base(chance)
        rows.append(line("K5", f"control {index}", rules, "c", inputs, facts))
        for label, change in REFUSALS:
            changed, changed_inputs, compositions = change(rules, inputs)
            row = line("K5", f"{label} ({index})", changed, "c", changed_inputs, facts,
                       compositions=compositions, answer=COMPILE)
            rows.append(row)
    return rows


FACT_REFUSALS = [
    ("a fact missing", lambda facts: {"f0": facts["f0"]}),
    ("a fact more", lambda facts: {**facts, "f2": 1}),
    ("a result given as a fact", lambda facts: {**facts, "a": 0}),
    ("a fact as text", lambda facts: {**facts, "f1": str(facts["f1"])}),
    ("a fact as a Boolean", lambda facts: {**facts, "f1": True}),
    ("a fact of null", lambda facts: {**facts, "f1": None}),
    ("a fraction for an integer", lambda facts: {**facts, "f1": 0.5}),
]


def reading_facts(chance, rounds=10):
    """K6: the caller gives exactly the composition's facts, each of its kind; a result cannot be given."""
    rows = []
    for index in range(rounds):
        rules, inputs, facts = base(chance)
        rows.append(line("K6", f"control {index}", rules, "c", inputs, facts))
        for label, change in FACT_REFUSALS:
            rows.append(line("K6", f"{label} ({index})", rules, "c", inputs, change(facts), answer=EVALUATE))
    return rows
