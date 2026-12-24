"""Expression trees of the oracle: their value by docs/rules.md, and their text with few or full parentheses."""
from fractions import Fraction

from exact import code_units, divide, literal_of, power, refuse, rounding_of

# Binding levels of docs/rules.md, "Grammar", from the loosest to the tightest.
CONDITIONAL, OR, AND, NOT, COMPARISON, SUM, PRODUCT, SIGN, POWER, PRIMARY = range(1, 11)
LEVELS = {"fail": PRODUCT, "if": CONDITIONAL, "or": OR, "and": AND, "not": NOT, "cmp": COMPARISON, "neg": SIGN, "pos": SIGN}
BINARY = {"+": SUM, "-": SUM, "*": PRODUCT, "/": PRODUCT, "**": POWER}
ARITHMETIC = {
    "+": lambda left, right: left + right,
    "-": lambda left, right: left - right,
    "*": lambda left, right: left * right,
    "/": divide,
    "**": power,
}
ORDER = {
    "<": lambda left, right: left < right,
    "<=": lambda left, right: left <= right,
    ">": lambda left, right: left > right,
    ">=": lambda left, right: left >= right,
    "==": lambda left, right: left == right,
    "!=": lambda left, right: left != right,
}


def level_of(tree):
    kind = tree[0]
    if kind == "bin":
        return BINARY[tree[1]]
    return LEVELS.get(kind, PRIMARY)


def value_of(tree, bindings):
    """The value of a well-typed tree; a refusal raises Invalid. `and`, `or` and `if` are lazy."""
    kind = tree[0]
    if kind == "num":
        return literal_of(tree[1])
    if kind == "field":
        return value_of(tree[1], bindings)[tree[2]]
    if kind in ("str", "bool", "in"):
        return {"str": lambda: tree[1], "bool": lambda: tree[1] == "true", "in": lambda: bindings[tree[1]]}[kind]()
    if kind == "bin":
        return ARITHMETIC[tree[1]](value_of(tree[2], bindings), value_of(tree[3], bindings))
    if kind in ("neg", "pos"):
        operand = value_of(tree[1], bindings)
        return -operand if kind == "neg" else operand
    return logic_of(tree, bindings)


def logic_of(tree, bindings):
    kind = tree[0]
    if kind == "cmp":
        return ORDER[tree[1]](value_of(tree[2], bindings), value_of(tree[3], bindings))
    if kind == "and":
        return value_of(tree[1], bindings) and value_of(tree[2], bindings)
    if kind == "or":
        return value_of(tree[1], bindings) or value_of(tree[2], bindings)
    if kind == "not":
        return not value_of(tree[1], bindings)
    if kind == "if":
        return value_of(tree[1] if value_of(tree[2], bindings) else tree[3], bindings)
    if kind == "round":
        return rounding_of(value_of(tree[1], bindings), int(tree[2]), tree[3])
    if kind == "len":
        return Fraction(len(value_of(tree[1], bindings)))
    if kind == "fail":
        refuse("division by zero")
    raise ValueError("unknown tree " + kind)


def text_at(tree, needed, full):
    text = text_of(tree, full)
    if level_of(tree) < needed or (full and level_of(tree) < PRIMARY):
        return f"({text})"
    return text


def binary_text(tree, full):
    level = BINARY[tree[1]]
    if tree[1] == "**":
        return f"{text_at(tree[2], PRIMARY, full)} ** {text_at(tree[3], SIGN, full)}"
    return f"{text_at(tree[2], level, full)} {tree[1]} {text_at(tree[3], level + 1, full)}"


def text_of(tree, full=False):
    """The source of a tree, with the fewest parentheses or with one around every operation."""
    kind = tree[0]
    texts = {
        "num": lambda: tree[1],
        "in": lambda: tree[1],
        "bool": lambda: tree[1],
        "str": lambda: tree[2],
        "fail": lambda: "1 / 0",
        "bin": lambda: binary_text(tree, full),
        "neg": lambda: "-" + text_at(tree[1], SIGN, full),
        "pos": lambda: "+" + text_at(tree[1], SIGN, full),
        "cmp": lambda: f"{text_at(tree[2], SUM, full)} {tree[1]} {text_at(tree[3], SUM, full)}",
        "and": lambda: f"{text_at(tree[1], AND, full)} and {text_at(tree[2], NOT, full)}",
        "or": lambda: f"{text_at(tree[1], OR, full)} or {text_at(tree[2], AND, full)}",
        "not": lambda: "not " + text_at(tree[1], NOT, full),
        "if": lambda: f"{text_at(tree[1], OR, full)} if {text_at(tree[2], OR, full)} else {text_at(tree[3], CONDITIONAL, full)}",
        "round": lambda: f"round({text_of(tree[1], full)}, {tree[2]}, {tree[3]})",
        "len": lambda: f"utf16Length({text_of(tree[1], full)})",
        "field": lambda: f"{text_at(tree[1], PRIMARY, full)}.{tree[2]}",
    }
    return texts[kind]()


def text_literal(units, source):
    """A text literal: its code units and the source that writes them."""
    return ("str", tuple(units), source)


def plain_text(text):
    return text_literal(code_units(text), "'" + text + "'")
