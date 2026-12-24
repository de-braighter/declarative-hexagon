"""The cases of the laws K1 to K4 and K7 of COMPOSITIONS.md, each with the oracle's answer."""
import copy

from composition_draws import body_of, facts_of, graph_of
from composition_graphs import (
    answer_of, choice, composition_text, document_text, quotient, rule, substituted, sum_of, term,
)

NAME = "c"


def require(condition, message):
    """A check of the generator that `python3 -O` keeps, unlike `assert`."""
    if not condition:
        raise SystemExit("refused: " + message)


def line(law, label, rules, root, inputs, facts, compositions=None, answer=None):
    """One line: the rule document, the composition document, the facts and the expected answer."""
    return {
        "law": law, "label": label, "rules": document_text(rules),
        "compositions": compositions or composition_text(NAME, root, inputs), "composition": NAME,
        "facts": facts, **(answer or answer_of(rules, root, facts)),
    }


def drawn(chance):
    size = chance.randint(2, 7)
    externals, rules = graph_of(chance, size, chance.randint(1, 4))
    names = [name for name, _ in externals]
    chance.shuffle(names)
    return externals, rules, names


def substitution(chance, count=700):
    """K1: the answer is that of each reachable rule run once, in order, on the facts and results it names."""
    rows = []
    for index in range(count):
        externals, rules, names = drawn(chance)
        rows.append(line("K1", f"graph {index} of {len(rules)} rules", rules, rules[-1]["name"], names,
                         facts_of(chance, externals)))
    return rows


def inlining(chance, count=150):
    """K2: a rule over a dependency answers as one rule with the dependency's body written in its place."""
    rows = []
    for index in range(count):
        externals = [(f"f{position}", "number") for position in range(chance.randint(1, 3))]
        facts = facts_of(chance, externals)
        names = [name for name, _ in externals]
        inner = rule("a", externals, body_of(chance, names), "number")
        reads = names + ["a"]
        outer_body = sum_of([term("a", chance.choice([1, 2, -1]))] + [term(name, 1) for name in chance.sample(
            names, chance.randint(0, len(names)))], chance.randint(-2, 2))
        if chance.random() < 0.3:
            outer_body = quotient(outer_body, sum_of([term(chance.choice(reads), 1)], chance.choice([0, 1])))
        outer = rule("b", [(name, "number") for name in reads], outer_body, "number")
        single = rule("b", externals, substituted(outer_body, "a", inner["body"]), "number")
        composed = line("K2", f"pair {index}: b over a", [inner, outer], "b", names, facts)
        alone = line("K2", f"pair {index}: b with a written in", [single], "b", names, facts)
        require(answer_part(composed) == answer_part(alone), f"K2 pair {index} answers apart")
        rows += [composed, alone]
    return rows


def two_bodies(chance):
    """Two sums over `a` and `f0` that differ, so that `b1 - b2` depends on `a`."""
    while True:
        left, right = ((chance.choice([1, -2]), chance.randint(-2, 2)) for _ in range(2))
        if left[0] != right[0]:
            return tuple(sum_of([term("a", coefficient), term("f0", 1)], constant) for coefficient, constant in (left, right))


def sharing(chance, count=100):
    """K3: a rule that two rules read is the same as two copies of it under other names. Each pair gives a value."""
    rows = []
    index = 0
    while len(rows) < 2 * count:
        index += 1
        externals = [(f"f{position}", chance.choice(["integer", "number"])) for position in range(2)]
        facts = facts_of(chance, externals)
        names = [name for name, _ in externals]
        body = body_of(chance, names)
        kind = chance.choice(["integer", "number"])
        left, right = two_bodies(chance)
        shared = [rule("a", externals, body, kind),
                  rule("b1", [("a", kind), ("f0", externals[0][1])], left, "number"),
                  rule("b2", [("a", kind), ("f0", externals[0][1])], right, "number"),
                  rule("d", [("b1", "number"), ("b2", "number")], sum_of([term("b1", 1), term("b2", -1)], 0), None)]
        copies = [rule("a1", externals, body, kind), rule("a2", externals, body, kind),
                  rule("b1", [("a1", kind), ("f0", externals[0][1])], substituted_name(left, "a", "a1"), "number"),
                  rule("b2", [("a2", kind), ("f0", externals[0][1])], substituted_name(right, "a", "a2"), "number"),
                  shared[3]]
        one = line("K3", f"pair {index}: a read twice", shared, "d", names, facts)
        two = line("K3", f"pair {index}: two copies of a", copies, "d", names, facts)
        if "expected" not in one:
            continue
        require(answer_part(one) == answer_part(two), f"K3 pair {index} answers apart")
        rows += [one, two]
    return rows


def substituted_name(tree, old, new):
    result = copy.deepcopy(tree)
    for part in result["terms"]:
        if part["name"] == old:
            part["name"] = new
    return result


def answer_part(row):
    return {key: row[key] for key in ("expected", "invalid") if key in row}


def moved_rules(chance, rules):
    """The rules in another order than drawn."""
    moved = copy.deepcopy(rules)
    while [item["name"] for item in moved] == [item["name"] for item in rules]:
        chance.shuffle(moved)
    return moved


def moved_inputs(chance, rules):
    """Each rule's inputs in another order where it has two or more, and one rule at least moved."""
    moved = copy.deepcopy(rules)
    for item in moved:
        drawn_order = item["inputs"][:]
        while len(drawn_order) > 1 and item["inputs"] == drawn_order:
            chance.shuffle(item["inputs"])
    return moved


def order(chance, count=100):
    """K4: the order of the rules, of each rule's inputs, of the composition's inputs and of the compositions
    in their document does not change an answer. Each pair has a value, three rules or more, a rule with two inputs
    or more and two facts or more; each change is a line of its own beside the line that makes all four."""
    rows = []
    index = 0
    while len(rows) < 6 * count:
        externals, rules, names = drawn(chance)
        facts = facts_of(chance, externals)
        root = rules[-1]["name"]
        written = line("K4", f"order {index} as drawn", rules, root, names, facts)
        if "expected" not in written or len(rules) < 3 or len(names) < 2 or \
                max(len(item["inputs"]) for item in rules) < 2:
            continue
        shuffled = list(reversed(names))
        first = rules[0]
        before = composition_text("first", first["name"], [name for name, _ in first["inputs"]])
        both = before + composition_text(NAME, root, names)
        answer = answer_part(written)
        all_moved = moved_inputs(chance, moved_rules(chance, rules))
        rows += [
            written,
            line("K4", f"order {index}: rules moved", moved_rules(chance, rules), root, names, facts, answer=answer),
            line("K4", f"order {index}: inputs of each rule moved", moved_inputs(chance, rules), root, names, facts,
                 answer=answer),
            line("K4", f"order {index}: facts listed in another order", rules, root, shuffled, facts, answer=answer),
            line("K4", f"order {index}: another composition before", rules, root, names, facts, compositions=both,
                 answer=answer),
            line("K4", f"order {index}: all four moved", all_moved, root, shuffled, facts,
                 compositions=before + composition_text(NAME, root, shuffled), answer=answer),
        ]
        index += 1
    return rows


def failing_dependency(kind, facts, fails):
    """A rule `a` over f0 and f1 that fails by `kind` when `fails`, and gives a value otherwise."""
    externals = [("f0", "integer"), ("f1", "integer")]
    if kind == "division":
        bottom = sum_of([term("f0", 1)], -facts["f0"] if fails else 0)
        return rule("a", externals, quotient(sum_of([term("f1", 1)], 1), bottom), "number")
    if kind == "guard":
        return rule("a", externals, sum_of([term("f1", 1)], 0), "number", guard=("f0", facts["f0"] if fails else -7))
    top = sum_of([term("f1", 2)], 1)
    return rule("a", externals, quotient(top, sum_of([], 2 if fails else 1)), "integer")


FAILURES = ("division", "guard", "fraction")


def eagerness(chance, count=50):
    """K7: every reachable rule runs, so a failing dependency fails the composition even where the root's own
    conditional would not read it, or where the root lists it and does not read it at all; the control differs only
    in that the dependency does not fail. Inside one rule a conditional stays lazy."""
    rows = []
    for index in range(count):
        facts = {"f0": chance.randint(1, 6), "f1": chance.randint(-6, 6)}
        kind = FAILURES[index % len(FAILURES)]
        unread = index % 2 == 1
        for fails in (True, False):
            dependency = failing_dependency(kind, facts, fails)
            otherwise = sum_of([term("f1", -1)], 0) if unread else sum_of([term("a", 1)], 0)
            root_body = choice("f0", 0, sum_of([term("f1", 1)], 0), otherwise)
            root = rule("r", [("f0", "integer"), ("f1", "integer"), ("a", dependency["returns"])], root_body, None)
            label = f"a dependency that fails by its {kind}" if fails else f"the same dependency that does not fail"
            reads = " and is not read" if unread else ""
            rows.append(line("K7", f"eager {index}: {label}{reads}", [dependency, root], "r", ["f0", "f1"], facts))
    return rows + laziness(chance, count)


def laziness(chance, count):
    """K7, its last sentence: a branch that would divide by zero is not evaluated when the test does not take it,
    in the root and in a dependency."""
    rows = []
    for index in range(count):
        taken = index % 2 == 0
        facts = {"f0": chance.randint(1, 6) if taken else chance.randint(-6, 0), "f1": chance.randint(-6, 6)}
        externals = [("f0", "integer"), ("f1", "integer")]
        lazy = choice("f0", 0, sum_of([term("f1", 1)], 0),
                      quotient(sum_of([term("f1", 1)], 0), sum_of([term("f0", 1), term("f0", -1)], 0)))
        if index % 4 < 2:
            rules = [rule("r", externals, lazy, None)]
            where = "the root"
        else:
            rules = [rule("a", externals, lazy, "number"),
                     rule("r", [("a", "number"), ("f1", "integer")], sum_of([term("a", 1), term("f1", 1)], 0), None)]
            where = "a dependency"
        label = "the safe branch taken" if taken else "the branch that divides by zero taken"
        rows.append(line("K7", f"lazy {index}: {where}, {label}", rules, "r", ["f0", "f1"], facts))
    return rows
