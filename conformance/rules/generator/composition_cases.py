"""The cases of the laws K1 to K4 and K7 of COMPOSITIONS.md, each with the oracle's answer."""
import copy

from composition_draws import body_of, facts_of, graph_of
from composition_graphs import (
    answer_of, choice, composition_text, document_text, quotient, rule, substituted, sum_of, term,
)

NAME = "c"


def line(law, label, rules, root, inputs, facts, compositions=None, answer=None):
    """One line: the rule document, the composition document, the facts and the expected answer."""
    return {
        "law": law, "label": label, "rules": document_text(rules),
        "compositions": compositions or composition_text(NAME, root, inputs), "composition": NAME,
        "facts": facts, **(answer or answer_of(rules, root, facts)),
    }


def drawn(chance):
    size = chance.randint(1, 7)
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
        assert {key: composed[key] for key in ("expected", "invalid") if key in composed} == \
            {key: alone[key] for key in ("expected", "invalid") if key in alone}
        rows += [composed, alone]
    return rows


def sharing(chance, count=100):
    """K3: a rule that two rules read is the same as two copies of it under other names."""
    rows = []
    for index in range(count):
        externals = [(f"f{position}", chance.choice(["integer", "number"])) for position in range(2)]
        facts = facts_of(chance, externals)
        names = [name for name, _ in externals]
        body = body_of(chance, names)
        kind = chance.choice(["integer", "number"])
        left, right = (sum_of([term("a", chance.choice([1, -2])), term("f0", 1)], chance.randint(-2, 2))
                       for _ in range(2))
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
        assert one.get("expected") == two.get("expected") and one.get("invalid") == two.get("invalid")
        rows += [one, two]
    return rows


def substituted_name(tree, old, new):
    result = copy.deepcopy(tree)
    for part in result["terms"]:
        if part["name"] == old:
            part["name"] = new
    return result


def order(chance, count=100):
    """K4: the order of the rules, of each rule's inputs, of the composition's inputs and of the compositions
    in their document does not change an answer."""
    rows = []
    for index in range(count):
        externals, rules, names = drawn(chance)
        facts = facts_of(chance, externals)
        root = rules[-1]["name"]
        written = line("K4", f"order {index} as drawn", rules, root, names, facts)
        moved = copy.deepcopy(rules)
        chance.shuffle(moved)
        for item in moved:
            chance.shuffle(item["inputs"])
        shuffled = names[:]
        chance.shuffle(shuffled)
        first = rules[0]
        before = composition_text("first", first["name"], [name for name, _ in first["inputs"]])
        both = before + composition_text(NAME, root, shuffled)
        rows += [written, line("K4", f"order {index} moved", moved, root, shuffled, facts, compositions=both,
                                answer={key: written[key] for key in ("expected", "invalid") if key in written})]
    return rows


def eagerness(chance, count=50):
    """K7: every reachable rule runs, so a failing dependency fails the composition even where the root's own
    conditional would not read it; the control differs only in that the dependency does not fail."""
    rows = []
    for index in range(count):
        externals = [("f0", "integer"), ("f1", "integer")]
        facts = {"f0": chance.randint(1, 6), "f1": chance.randint(-6, 6)}
        for fails in (True, False):
            bottom = sum_of([term("f0", 1)], -facts["f0"] if fails else 0)
            dependency = rule("a", externals, quotient(sum_of([term("f1", 1)], 1), bottom), "number")
            root_body = choice("f0", 0, sum_of([term("f1", 1)], 0), sum_of([term("a", 1)], 0))
            root = rule("r", [("f0", "integer"), ("f1", "integer"), ("a", "number")], root_body, None)
            label = "a dependency that fails" if fails else "the same dependency that does not fail"
            rows.append(line("K7", f"eager {index}: {label}", [dependency, root], "r", ["f0", "f1"], facts))
    return rows
