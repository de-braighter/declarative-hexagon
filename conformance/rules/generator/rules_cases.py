"""Cases of derivations (L8), guards (L9), folds (L10) and the contracts of inputs and results (L11, L12)."""
from case import case, facts_text
from draw import boolean_tree, fact_number, number_tree
from rules import Rule

INPUTS = [("a", "number"), ("b", "number")]
ONE = ("num", "1")


def facts_of_two(chance):
    return facts_text([("a", fact_number(chance)), ("b", fact_number(chance))])


def derivations(chance):
    """L8: every derivation runs in order, also one that nothing reads; the control divides by one."""
    rows = []
    for index in range(50):
        first = number_tree(chance, 3, ["a", "b"])
        result = number_tree(chance, 3, ["a", "b", "d"])
        facts = facts_of_two(chance)  # one set of facts per pair, so the control differs in one place (review 2, M1)
        for label, divisor in (("an unused derivation that fails", ("num", "0")), ("the same derivation", ONE)):
            derive = [("d", first), ("unused", ("bin", "/", ("in", "d"), divisor))]
            rule = Rule(INPUTS, result, derive=derive)
            rows.append(case("L8", f"{label} {index}", rule, facts))
    return rows


def guards(chance):
    """L9: a false guard refuses before any derivation; a true guard lets the rule run."""
    rows = []
    for index in range(50):
        guard = boolean_tree(chance, 2, ["a", "b"])
        result = number_tree(chance, 3, ["a", "b"])
        facts = facts_of_two(chance)
        for label, test in (("the guard", guard), ("the guard negated", ("not", guard))):
            rule = Rule(INPUTS, result, guard=test, derive=[("d", ("bin", "/", ONE, ("in", "a")))])
            rows.append(case("L9", f"{label} {index}", rule, facts))
    return rows


COUNTS = ["0", "1", "2", "3", "7", "20", "600", "3.0", "1E+2", "-0"]
# A count refused when the fold runs, and its control that differs in that count alone.
REFUSED_COUNTS = [("601", "600"), ("-1", "1"), ("2.5", "2"), ("1E+3", "1E+2"), ("600.5", "600")]
DRAWN_FOLDS = 100
REFUSED_FOLDS = 100


def fold_rule(chance, contract):
    if chance.random() < 0.5:
        step = ("bin", "+", ("in", "acc"), number_tree(chance, 4, ["a"]))
        return Rule([("n", contract), ("a", "number")], fold={"source": ("in", "n"), "seed": ONE, "step": step})
    seed = {"total": ("num", "0"), "count": ("num", "0")}
    step = {"total": ("bin", "+", ("field", ("in", "acc"), "total"), ("in", "a")),
            "count": ("bin", "+", ("field", ("in", "acc"), "count"), ONE)}
    finish = {"mean": ("bin", "/", ("field", ("in", "acc"), "total"), ("field", ("in", "acc"), "count"))}
    fold = {"source": ("in", "n"), "seed": seed, "step": step}
    if chance.random() < 0.5:
        fold["finish"] = finish
    return Rule([("n", contract), ("a", "number")], fold=fold)


def folds(chance):
    """L10: a fold over a count from 0 to 600, its seed, steps and finish."""
    rows = []
    for index in range(DRAWN_FOLDS):
        rows.append(fold_case(chance, chance.choice(COUNTS), index))
    for index in range(REFUSED_FOLDS):
        refused, control = chance.choice(REFUSED_COUNTS)
        contract, state = ("integer" if chance.random() < 0.5 else "number"), chance.getstate()
        rows.append(fold_case(chance, refused, index, contract))
        chance.setstate(state)  # the control draws the same rule and facts
        rows.append(fold_case(chance, control, index, contract))
    return rows


def fold_case(chance, count, index, contract=None):
    contract = contract or ("integer" if chance.random() < 0.5 else "number")
    rule = fold_rule(chance, contract)
    facts = facts_text([("n", count), ("a", fact_number(chance) if chance.random() < 0.7 else "1.5")])
    return case("L10", f"fold over {count} as {contract} {index}", rule, facts)


CONTRACT_INPUTS = [("a", "number"), ("n", "integer"), ("f", "boolean"), ("s", "string"), ("e", ["Low", "High"])]
GOOD = [("a", "1.5"), ("n", "4"), ("f", "true"), ("s", '"x"'), ("e", '"Low"')]
BAD = {
    "a": ['"1.5"', "true", "null", "[1]", "{}"],
    "n": ["1.5", '"4"', "null", "1E-1", "false"],
    "f": ["1", '"true"', "null", "0"],
    "s": ["1", "true", "null", '["x"]'],
    "e": ['"low"', '"Medium"', "1", "null", '""'],
}
GOOD_FORMS = {"a": ["0", "-0.0", "1E+3", "1e-3"], "n": ["1.0", "1E+3", "-0", "4.000"],
              "f": ["false"], "s": ['""', '"\\ud800"'], "e": ['"High"']}


def contract_result():
    return {"sum": ("bin", "+", ("in", "a"), ("in", "n")), "flag": ("in", "f"), "text": ("in", "s"),
            "level": ("in", "e")}


def input_contracts(chance):
    """L11: a fact that its contract refuses, with a control that it admits."""
    rows = []
    rule = Rule(CONTRACT_INPUTS, contract_result())
    for index in range(100):
        name = chance.choice([name for name, _ in CONTRACT_INPUTS])
        facts = dict(GOOD)
        kind = chance.random()
        if kind < 0.15:
            del facts[name]
        elif kind < 0.3:
            facts["extra"] = "1"
        else:
            facts[name] = chance.choice(BAD[name])
        rows.append(case("L11", f"a refused fact {name} {index}", rule, facts_text(facts.items())))
        control = dict(GOOD)
        if kind >= 0.3:  # a missing or an extra fact has the good facts as its control (review 2, N7)
            control[name] = chance.choice(GOOD_FORMS[name])
        rows.append(case("L11", f"an admitted fact {name} {index}", rule, facts_text(control.items())))
    return rows


def indivisible(chance, divisor):
    """A whole number that the divisor does not divide, so the quotient is a fraction (review 2, S1)."""
    number = chance.randint(1, 10**7)
    return number if number % divisor else number + 1


def return_contracts(chance):
    """L12: a result outside its declared integer contract, with a control that rounds it first."""
    rows = []
    for index in range(50):
        divisor = chance.choice([3, 7, 9])
        tree = ("bin", "/", ("in", "a"), ("num", str(divisor)))
        facts = facts_text([("a", str(indivisible(chance, divisor)))])
        rows.append(case("L12", f"a fraction as integer {index}", Rule([("a", "integer")], tree, returns="integer"), facts))
        control = ("round", tree, "0", chance.choice(["HALF_UP", "HALF_EVEN"]))
        rows.append(case("L12", f"rounded as integer {index}", Rule([("a", "integer")], control, returns="integer"), facts))
    return rows
