"""Cases of arithmetic (L1 to L5), reading facts (L15) and the bound of digits."""
from case import case, facts_text
from draw import MODES, fact_number, number_literal, number_tree, small_literal
from rules import Rule

TREES = 650
PRECEDENCE_DRAWS = 25
DRAWN_ROUNDINGS = 320
IDEMPOTENCE_PAIRS = 25
# Negatives that round to zero, whose answer is 0 and never -0 (review 2, S3).
TO_ZERO = ["-0.004", "-0.0049", "-0.001", "-0.005", "-0.0040", "-0.00001", "-0.004999", "-0.003", "-0.0005", "-0.002"]
DIVISION_PAIRS = 150
POWER_LIMIT_PAIRS = 100
LAW_PAIRS = 300
INPUTS = [("a", "number"), ("b", "number")]


def drawn_facts(chance):
    return facts_text([("a", fact_number(chance)), ("b", fact_number(chance))])


def arithmetic(chance):
    """L1: each tree twice, with the fewest and with full parentheses, on the same facts."""
    rows = []
    for index in range(TREES):
        tree = number_tree(chance, 0, ["a", "b"])
        facts = drawn_facts(chance)
        for full in (False, True):
            label = f"tree {index} with {'full' if full else 'the fewest'} parentheses"
            rows.append(case("L1", label, Rule(INPUTS, tree, full=full), facts))
    return rows


def field_sides(chance):
    x, y, z = (number_tree(chance, 3, ["a", "b"]) for _ in range(3))
    nonzero = ("num", str(chance.randint(1, 999)))
    return {
        "commutative sum": (("bin", "+", x, y), ("bin", "+", y, x)),
        "commutative product": (("bin", "*", x, y), ("bin", "*", y, x)),
        "associative sum": (("bin", "+", ("bin", "+", x, y), z), ("bin", "+", x, ("bin", "+", y, z))),
        "associative product": (("bin", "*", ("bin", "*", x, y), z), ("bin", "*", x, ("bin", "*", y, z))),
        "distributive": (("bin", "*", x, ("bin", "+", y, z)), ("bin", "+", ("bin", "*", x, y), ("bin", "*", x, z))),
        "identity of the sum": (("bin", "+", x, ("num", "0")), x),
        "identity of the product": (("bin", "*", x, ("num", "1")), x),
        "difference with itself": (("bin", "-", x, x), ("if", ("num", "0"), ("cmp", "==", x, x), ("num", "0"))),
        "quotient times divisor": (("bin", "*", ("bin", "/", x, nonzero), nonzero), x),
    }


def field_laws(chance):
    """L2: both sides of a law as two cases with one answer."""
    rows = []
    for index in range(LAW_PAIRS):
        name, (left, right) = chance.choice(sorted(field_sides(chance).items()))
        facts = drawn_facts(chance)
        rows.append(case("L2", f"{name} {index}, left side", Rule(INPUTS, left), facts))
        rows.append(case("L2", f"{name} {index}, right side", Rule(INPUTS, right), facts))
    return rows


def division(chance):
    """L3: a division by zero wherever it is evaluated, each with a control that divides by one."""
    rows = []
    for index in range(DIVISION_PAIRS):
        tree = number_tree(chance, 2, ["a", "b"])
        zero = chance.choice([("num", "0"), ("num", "0.000"), ("bin", "-", ("in", "a"), ("in", "a"))])
        facts = drawn_facts(chance)
        rows.append(case("L3", f"division by zero {index}", Rule(INPUTS, ("bin", "/", tree, zero)), facts))
        rows.append(case("L3", f"division by one {index}", Rule(INPUTS, ("bin", "/", tree, ("num", "1"))), facts))
    return rows


# A power refused when it runs, and its control that differs in the exponent alone (review 2, M2).
POWER_LIMITS = [
    (("2", "601"), ("2", "600")), (("0.5", "601"), ("0.5", "600")), (("2", "-601"), ("2", "-600")),
    (("0", "0"), ("0", "1")), (("0", "-1"), ("0", "2")), (("7", "0.5"), ("7", "2.0")), (("3", "1.5"), ("3", "0")),
]


def power_limits(chance):
    """L4: the limits of a power, with the exponent as a literal or as a fact."""
    rows = []
    for index in range(POWER_LIMIT_PAIRS // 2):
        for side, (base, exponent) in zip(("refused", "control"), chance.choice(POWER_LIMITS)):
            rows.extend(power_cases(base, exponent, f"{side} {index}"))
    return rows


def power_cases(base, exponent, label):
    """A power with the exponent as a literal, with its sign as a sign, and as a fact."""
    magnitude = ("num", exponent.lstrip("-"))
    literal = ("neg", magnitude) if exponent.startswith("-") else magnitude
    facts = facts_text([("x", base), ("n", exponent)])
    rule = Rule([("x", "number"), ("n", "number")], ("bin", "**", ("in", "x"), ("in", "n")))
    return [case("L4", f"power {base} ** {exponent}, {label}", Rule([], ("bin", "**", ("num", base), literal))),
            case("L4", f"power of facts {base} ** {exponent}, {label}", rule, facts)]


def power_precedence(chance):
    """L4: a sign is looser than a power, and a power is right-associative."""
    rows = []
    for index in range(PRECEDENCE_DRAWS):
        x, n = small_literal(chance), ("num", str(chance.randint(0, 3)))
        # The inner power stays at most 2 ** 3, so the outer exponent keeps within the bound of section 4.
        trees = [("neg", ("bin", "**", x, n)), ("bin", "**", x, ("bin", "**", ("num", str(chance.randint(0, 2))), n))]
        for kind, tree in enumerate(trees):
            for full in (False, True):
                rows.append(case("L4", f"precedence of a power {index}.{kind}, full {full}", Rule([], tree, full=full)))
    return rows


def tie(chance, places, sign=None, parity=None):
    """A value exactly halfway at the places, with its sign and the parity of its kept digit when given."""
    units = chance.randint(0, 10**6)
    if parity is not None:
        units += (units + parity) % 2
    sign = chance.choice(["", "-"]) if sign is None else sign
    text = str(units * 10 + 5).rjust(places + 2, "0")
    whole, fraction = text[: len(text) - places - 1] or "0", text[len(text) - places - 1 :]
    return f"{sign}{whole}.{fraction}"


def rounding(chance):
    """L5: ties and other values at every place, both modes, and symmetry as pairs."""
    rows = []
    cells = [(places, mode, sign, parity) for places in range(19) for mode in MODES for sign in ("", "-")
             for parity in (0, 1)]
    for index, (places, mode, sign, parity) in enumerate(cells):
        rows.append(rounding_case(tie(chance, places, sign, parity), places, mode, f"tie cell {index}"))
    for index in range(DRAWN_ROUNDINGS - len(cells)):
        places = chance.randint(0, 18)
        value = tie(chance, places) if chance.random() < 0.4 else fact_number(chance)
        rows.append(rounding_case(value, places, chance.choice(MODES), str(index)))
    for index, value in enumerate(TO_ZERO):
        rows.append(rounding_case(value, 2, MODES[index % 2], f"to zero {index}"))
    for index in range(IDEMPOTENCE_PAIRS):
        places, mode, value = str(chance.randint(0, 18)), chance.choice(MODES), fact_number(chance)
        once = ("round", ("in", "x"), places, mode)
        for side, tree in (("once", once), ("twice", ("round", once, places, mode))):
            rows.append(case("L5", f"idempotence {index}, {side}", Rule([("x", "number")], tree), facts_text([("x", value)])))
    for index in range(100):
        places, mode, value = str(chance.randint(0, 18)), chance.choice(MODES), tie(chance, 3)
        left = ("round", ("neg", ("in", "x")), places, mode)
        right = ("neg", ("round", ("in", "x"), places, mode))
        rows.append(case("L5", f"symmetry {index}, left", Rule([("x", "number")], left), facts_text([("x", value)])))
        rows.append(case("L5", f"symmetry {index}, right", Rule([("x", "number")], right), facts_text([("x", value)])))
    return rows + rounding_places()


def rounding_case(value, places, mode, label):
    rule = Rule([("x", "number")], ("round", ("in", "x"), str(places), mode))
    return case("L5", f"round {value} to {places} places {mode}, {label}", rule, facts_text([("x", value)]))


REFUSED_PLACES = ["19", "2.0", "-1", "1+1", "99", "x", "1e1", "+1", "1.5", "(2)"]


def rounding_places():
    """L5: places that are refused when the document is read, each with a control of a bare digit token."""
    rows = []
    for places in REFUSED_PLACES:
        document = f'r:\n  inputs: {{}}\n  result: "round(1.005, {places}, HALF_UP)"\n'
        rows.append(case("L5", f"round to the places {places}", None, compile_invalid=True, document=document))
        control = Rule([], ("round", ("num", "1.005"), "018" if places == "19" else "2", "HALF_UP"))
        rows.append(case("L5", f"control of the places {places}", control))
    return rows
