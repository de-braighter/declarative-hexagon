"""The cases of the laws K5 and K6 of COMPOSITIONS.md: refused graphs and refused facts, each with its control.

Each refusal changes one thing of a valid composition, its control. The control is a line of its own with the
oracle's answer, so a build that refuses the control for another reason is found.
"""
import copy
from composition_cases import NAME, line
from composition_graphs import answer_of, composition_text, quotient, rule, sum_of, term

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
    extras = [rule("k", [], sum_of([], 1), None), rule("j", [("f0", "integer")], sum_of([term("f0", 1)], 0), None)]
    facts = {"f0": chance.randint(-6, 6), "f1": chance.randint(-6, 6)}
    return rules, extras, ["f0", "f1"], facts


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
    return rules, [], text_of(NAME, "missing", [])


def extra_key(rules, inputs):
    return rules, inputs, text_of(NAME, "c", inputs, "  title: x\n")


def missing_inputs(rules, inputs):
    return rules, [], f"{NAME}:\n  root: k\n"


def bad_name(rules, inputs):
    return rules, inputs, text_of(NAME, "c", inputs) + text_of("1c", "c", inputs)


def scalar_inputs(rules, inputs):
    return rules, ["f0"], f"{NAME}:\n  root: j\n  inputs: f0\n"


def mapping_inputs(rules, inputs):
    return rules, ["f0"], f"{NAME}:\n  root: j\n  inputs: {{f0: x}}\n"


def empty_document(rules, inputs):
    return rules, inputs, "{}\n"


def twice(rules, inputs):
    return rules, inputs, text_of(NAME, "c", inputs) + text_of(NAME, "c", inputs)


def another_refused(rules, inputs):
    return rules, inputs, text_of(NAME, "c", inputs) + text_of("d", "missing", [])


def list_document(rules, inputs):
    return rules, inputs, f"- {NAME}\n"


def definition_text(rules, inputs):
    return rules, inputs, f"{NAME}: c\n"


def root_list(rules, inputs):
    return rules, inputs, f"{NAME}:\n  root: [c]\n  inputs: [{', '.join(inputs)}]\n"


def input_list(rules, inputs):
    return rules, inputs, f"{NAME}:\n  root: c\n  inputs: [[f0], f1]\n"


def raw_tab(rules, inputs):
    """A tab where YAML admits one, between the entries of a flow list; the subset of docs/rules.md refuses it."""
    return rules, inputs, f"{NAME}:\n  root: c\n  inputs: [{',\t'.join(inputs)}]\n"


def slash_escape(rules, inputs):
    """A backslash before a slash in a comment, which YAML admits and the subset refuses."""
    return rules, inputs, text_of(NAME, "c", inputs) + "# a\\/b\n"


def missing_root(rules, inputs):
    return rules, inputs, f"{NAME}:\n  inputs: [{', '.join(inputs)}]\n"


def reserved_name(word):
    def change(rules, inputs):
        return rules, inputs, text_of(NAME, "c", inputs) + text_of(word, "c", inputs)
    return change


def bad_before(rules, inputs):
    return rules, inputs, text_of("d", "missing", []) + text_of(NAME, "c", inputs)


def names_in_case(rules, inputs):
    """The root reads `A` beside `b`, a copy of `a` but for its name; only the case of the names clashes."""
    changed = copy.deepcopy(rules)
    twin = copy.deepcopy(changed[0])
    twin["name"] = "A"
    changed[2]["inputs"].append(("A", twin["returns"]))
    return [twin, *changed], inputs, None


def fact_named_unreached_rule(rules, inputs):
    """The root reads `k` and lists it as a fact; the rule `k` is never reached, since a fact is read first."""
    changed = copy.deepcopy(rules)
    changed[2]["inputs"].append(("k", "integer"))
    return changed, inputs + ["k"], None


REFUSALS = [
    ("an input that is neither a fact nor a rule", without_rule, "chain"),
    ("a fact named as a rule", ambiguous, "chain"),
    ("a fact named as a rule that the control does not reach", fact_named_unreached_rule, "chain"),
    ("a cycle of two rules", cycle, "chain"),
    ("a rule that reads itself", self_cycle, "chain"),
    ("a fact that no rule reads", unused, "chain"),
    ("a fact named twice", duplicate, "chain"),
    ("a result read as the other kind of number", kind_mismatch, "chain"),
    ("a dependency without a declared return", undeclared_return, "chain"),
    ("one fact read as two kinds", fact_kinds_differ, "chain"),
    ("a root that is no rule", unknown_root, "empty"),
    ("a member besides root and inputs", extra_key, "chain"),
    ("a composition without inputs", missing_inputs, "empty"),
    ("a composition name that is no name", bad_name, "chain"),
    ("inputs that are a text", scalar_inputs, "one"),
    ("inputs that are a mapping", mapping_inputs, "one"),
    ("a document of no compositions", empty_document, "chain"),
    ("a composition named twice", twice, "chain"),
    ("a second composition that does not link", another_refused, "chain"),
    ("a document that is a list", list_document, "chain"),
    ("a definition that is a text", definition_text, "chain"),
    ("a root that is a list", root_list, "chain"),
    ("an input that is a list", input_list, "chain"),
    ("a raw tab between the listed facts", raw_tab, "chain"),
    ("a backslash before a slash in a comment", slash_escape, "chain"),
    ("a composition without root", missing_root, "chain"),
    ("a composition named by the keyword if", reserved_name("if"), "chain"),
    ("a composition named by the function round", reserved_name("round"), "chain"),
    ("a composition named acc", reserved_name("acc"), "chain"),
    ("a first composition that does not link", bad_before, "chain"),
    ("two reached rules whose names differ in case alone", names_in_case, "chain"),
]

# The control of each refusal: the valid composition that it changes in one place.
CONTROLS = {"chain": ("c", ["f0", "f1"]), "empty": ("k", []), "one": ("j", ["f0"])}


def linking(chance, rounds=6):
    """K5: each refusal of the linker, at compile, beside its control."""
    rows = []
    for index in range(rounds):
        chain, extras, inputs, facts = base(chance)
        rules = chain + extras
        for control, (root, listed) in CONTROLS.items():
            own = {name: facts[name] for name in listed}
            rows.append(line("K5", f"K5 control {control} {index}", rules, root, listed, own))
        for label, change, control in REFUSALS:
            changed, changed_inputs, compositions = change(rules, CONTROLS[control][1])
            own = {name: facts[name] for name in CONTROLS[control][1]}
            rows.append(line("K5", f"{label} ({index})", changed, "c", changed_inputs, own,
                             compositions=compositions, answer=COMPILE))
    return rows + reach(chance, rounds) + valid_documents(chance, rounds)


def reach(chance, rounds):
    """K1 beside a library: rules that the root does not reach neither run nor link, so none of them refuses but by
    the name of a listed fact (P2). Each such rule stands in a line of its own, and all of them in one more."""
    rows = []
    for index in range(rounds):
        chain, _, inputs, facts = base(chance)
        beside = [
            ("one that would divide by zero",
             rule("z1", [("f0", "integer")], quotient(sum_of([], 1), sum_of([term("f0", 1), term("f0", -1)], 0)), "number")),
            ("one without returns", rule("z2", [("f0", "integer")], sum_of([term("f0", 1)], 0), None)),
            ("one that reads an unlisted name", rule("z3", [("zz", "integer")], sum_of([term("zz", 1)], 0), "number")),
            ("one that reads a listed fact as the other type", rule("z4", [("f0", "number")], sum_of([term("f0", 1)], 0), "number")),
            ("one that reads a rule without returns", rule("z5", [("z6", "number")], sum_of([term("z6", 1)], 0), "number")),
            ("one named A beside the reached a", rule("A", [("f0", "integer")], sum_of([term("f0", 1)], 0), "number")),
        ]
        answer = answer_of(chain, "c", facts)
        for label, item in beside:
            extra = [item, rule("z6", [("f0", "integer")], sum_of([term("f0", 1)], 0), None)] if item["name"] == "z5" else [item]
            rows.append(line("K5", f"a rule the root does not reach, {label} ({index})", extra + chain, "c", inputs, facts,
                             answer=answer))
        every = [item for _, item in beside] + [rule("z6", [("f0", "integer")], sum_of([term("f0", 1)], 0), None)]
        rows.append(line("K5", f"every rule the root does not reach ({index})", every[:2] + chain + every[2:], "c",
                         inputs, facts, answer=answer))
    return rows + object_names(chance, rounds)


def object_names(chance, rounds):
    """Names that a JavaScript object already holds, as rules, facts and compositions: a port that keeps them in a
    plain object finds a member it never wrote."""
    rows = []
    for index in range(rounds):
        value = chance.randint(-6, 6)
        rules = [rule("valueOf", [("__proto__", "integer")], sum_of([term("__proto__", 2)], 1), "integer"),
                 rule("constructor", [("valueOf", "integer"), ("toString", "integer")],
                      sum_of([term("valueOf", 1), term("toString", -1)], 0), None)]
        facts = {"__proto__": value, "toString": chance.randint(-6, 6)}
        listed = ["__proto__", "toString"]
        named = line("K5", f"rules and facts named like members of an object ({index})", rules, "constructor", listed,
                     facts, compositions=composition_text("hasOwnProperty", "constructor", listed))
        rows.append({**named, "composition": "hasOwnProperty"})
        rows.append(line("K5", f"a root toString that is no rule ({index})", rules, "toString", [], {},
                         compositions=composition_text(NAME, "toString", []), answer=COMPILE))
        rows.append(line("K5", f"an unused fact hasOwnProperty ({index})", rules, "constructor",
                         listed + ["hasOwnProperty"], facts, answer=COMPILE))
        rows.append(line("K6", f"facts of __proto__ alone, toString missing ({index})", rules, "constructor", listed,
                         {"__proto__": value}, answer=EVALUATE))
    return rows


def valid_documents(chance, rounds):
    """Forms of a composition document that docs/rules.md admits: inputs before root, an alias, a composition named
    like a fact, and a rule named like the composition while another rule is the root."""
    rows = []
    for index in range(rounds):
        chain, _, inputs, facts = base(chance)
        listed = ", ".join(inputs)
        forms = [
            ("inputs written before root", f"{NAME}:\n  inputs: [{listed}]\n  root: c\n"),
            ("facts listed by an alias", f"first:\n  root: c\n  inputs: &facts [{listed}]\n{NAME}:\n  root: c\n  inputs: *facts\n"),
            ("a composition named like a fact", f"f0:\n  root: c\n  inputs: [{listed}]\n{NAME}:\n  root: c\n  inputs: [{listed}]\n"),
        ]
        for label, text in forms:
            rows.append(line("K5", f"{label} ({index})", chain, "c", inputs, facts, compositions=text))
        named = line("K5", f"a composition named like a rule that is not its root ({index})", chain, "c", inputs,
                     facts, compositions=composition_text("b", "c", inputs))
        rows.append({**named, "composition": "b"})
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


INTEGER_FORMS = [("3.0 for an integer", 3.0), ("-0.0 for an integer", -0.0)]


def reading_facts(chance, rounds=10):
    """K6: the caller gives exactly the composition's facts, each of its kind; a result cannot be given. An integer
    may be written with a point, as LAWS.md L11 admits."""
    rows = []
    for index in range(rounds):
        rules, _, inputs, facts = base(chance)
        rows.append(line("K6", f"K6 control {index}", rules, "c", inputs, facts))
        for label, value in INTEGER_FORMS:
            rows.append(line("K6", f"{label} ({index})", rules, "c", inputs, {**facts, "f1": value}))
        for label, change in FACT_REFUSALS:
            rows.append(line("K6", f"{label} ({index})", rules, "c", inputs, change(facts), answer=EVALUATE))
    return rows
