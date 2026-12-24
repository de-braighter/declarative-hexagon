"""Random trees and facts of a seeded generator. A power has a small base and exponent, so values stay small."""
MAX_DEPTH = 5
MAX_POWER = 12
MAX_BASE_DIGITS = 6
MAX_INTEGER_DIGITS = 30
MAX_PLACES = 20
MODES = ("HALF_UP", "HALF_EVEN")
COMPARISONS = ("<", "<=", ">", ">=", "==", "!=")


def digits(chance, count):
    return str(chance.randint(10 ** (count - 1) if count > 1 else 0, 10**count - 1))


def number_literal(chance, max_digits=MAX_INTEGER_DIGITS):
    whole = digits(chance, chance.randint(1, max_digits))
    if chance.random() < 0.1:
        whole = "0" * chance.randint(1, 2) + whole  # a leading zero, such as 007
    if chance.random() < 0.5:
        return ("num", whole)
    return ("num", whole + "." + fraction_digits(chance, chance.randint(1, MAX_PLACES)))


def fraction_digits(chance, count):
    """Digits after a point, which may begin with zero, such as the 05 of 1.05 (review 2, S5)."""
    return str(chance.randint(0, 10**count - 1)).rjust(count, "0")


def small_literal(chance):
    """A base of at most six digits in all, before and after its point (LAWS.md, section 4)."""
    if chance.random() < 0.3:
        return ("num", str(chance.randint(0, 9)))
    count = chance.randint(1, MAX_BASE_DIGITS)
    text = digits(chance, count)
    places = chance.randint(0, count - 1)
    return ("num", text[: count - places] + ("." + text[count - places :] if places else ""))


def power_tree(chance):
    base = small_literal(chance)
    if chance.random() < 0.3:
        base = ("neg", base)
    exponent = chance.randint(-MAX_POWER, MAX_POWER)
    literal = ("num", str(abs(exponent)))
    return ("bin", "**", base, ("neg", literal) if exponent < 0 else literal)


def number_leaf(chance, names):
    if names and chance.random() < 0.4:
        return ("in", chance.choice(names))
    return number_literal(chance)


def number_tree(chance, depth, names):
    """A tree of numbers over the inputs named."""
    if depth >= MAX_DEPTH or chance.random() < 0.25:
        return number_leaf(chance, names)
    choice = chance.random()
    if choice < 0.6:
        operation = chance.choice(["+", "-", "*", "/"])
        return ("bin", operation, number_tree(chance, depth + 1, names), number_tree(chance, depth + 1, names))
    if choice < 0.7:
        return power_tree(chance)
    if choice < 0.8:
        return (chance.choice(["neg", "pos"]), number_tree(chance, depth + 1, names))
    if choice < 0.9:
        places = str(chance.randint(0, 18))
        return ("round", number_tree(chance, depth + 1, names), places, chance.choice(MODES))
    test = boolean_tree(chance, depth + 1, names)
    return ("if", number_tree(chance, depth + 1, names), test, number_tree(chance, depth + 1, names))


def boolean_tree(chance, depth, names):
    """A tree of Booleans whose comparisons read numbers over the inputs named."""
    if depth >= MAX_DEPTH or chance.random() < 0.2:
        return ("bool", chance.choice(["true", "false"]))
    choice = chance.random()
    if choice < 0.4:
        operation = chance.choice(COMPARISONS)
        return ("cmp", operation, number_tree(chance, depth + 2, names), number_tree(chance, depth + 2, names))
    if choice < 0.75:
        operation = chance.choice(["and", "or"])
        return (operation, boolean_tree(chance, depth + 1, names), boolean_tree(chance, depth + 1, names))
    if choice < 0.9:
        return ("not", boolean_tree(chance, depth + 1, names))
    test = boolean_tree(chance, depth + 1, names)
    return ("if", boolean_tree(chance, depth + 1, names), test, boolean_tree(chance, depth + 1, names))


def fact_number(chance):
    """A number fact in one of the forms of JSON: integer, decimal, exponent, negative zero."""
    forms = [
        lambda: digits(chance, chance.randint(1, MAX_INTEGER_DIGITS)),
        lambda: digits(chance, chance.randint(1, 12)) + "." + fraction_digits(chance, chance.randint(1, MAX_PLACES)),
        lambda: digits(chance, chance.randint(1, 6)) + chance.choice(["e", "E"]) + chance.choice(["", "+", "-"]) + str(chance.randint(0, 9)),
        lambda: chance.choice(["-0", "-0.0", "0", "0.0", "1E-0", "25E-2"]),
        lambda: digits(chance, 18) + "." + digits(chance, 3),
    ]
    text = chance.choice(forms)()
    if text.lstrip("-").startswith("0") and len(text.split(".")[0].split("e")[0].split("E")[0].lstrip("-")) > 1:
        text = text.lstrip("-").lstrip("0") or "0"
    return ("-" + text) if chance.random() < 0.3 and not text.startswith("-") else text
