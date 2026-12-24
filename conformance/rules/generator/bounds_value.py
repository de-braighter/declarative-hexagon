"""The value of a tree of bounds_tree under W1 and W3, with lazy branches as L7 of LAWS.md states them."""
from fractions import Fraction

from bounds_tree import bounded, bounded_power
from exact import divide, literal_of, refuse, rounding_of

ARITHMETIC = {
    "+": lambda left, right: left + right,
    "-": lambda left, right: left - right,
    "*": lambda left, right: left * right,
    "/": divide,
}
COMPARISONS = {
    "<": lambda left, right: left < right,
    "<=": lambda left, right: left <= right,
    ">": lambda left, right: left > right,
    ">=": lambda left, right: left >= right,
    "==": lambda left, right: left == right,
    "!=": lambda left, right: left != right,
}


class Lazy:
    """The argument of a template call: evaluated at most once, and only when the body reads x (W3)."""

    def __init__(self, tree, bindings):
        self.tree, self.bindings, self.value, self.done = tree, bindings, None, False

    def force(self):
        if not self.done:
            self.value, self.done = value_of(self.tree, self.bindings), True
        return self.value


def name_value(label, bindings):
    if label in ("true", "false"):
        return label == "true"
    held = bindings[label]
    return held.force() if isinstance(held, Lazy) else held


def binary_value(operator, left, right, bindings):
    if operator == "and":
        return value_of(left, bindings) and value_of(right, bindings)
    if operator == "or":
        return value_of(left, bindings) or value_of(right, bindings)
    first, second = value_of(left, bindings), value_of(right, bindings)
    if operator in COMPARISONS:
        return COMPARISONS[operator](first, second)
    if operator == "**":
        return bounded_power(first, second)
    return bounded(ARITHMETIC[operator](first, second))


def call_value(operation, arguments, bindings):
    if operation == "round":
        amount, places, mode = arguments
        return bounded(rounding_of(value_of(amount, bindings), int(places[1]), mode[1]))
    if operation == "utf16Length":
        return Fraction(len(arguments[0][1]) - 2)
    refuse("unknown operation " + operation)


def value_of(tree, bindings):
    """The value of a tree over its bindings; a binding may be a Lazy argument of a template."""
    form = tree[0]
    if form == "lit":
        return literal_of(tree[1])
    if form == "name":
        return name_value(tree[1], bindings)
    if form == "x":
        return name_value("x", bindings)
    if form == "paren":
        return value_of(tree[1], bindings)
    if form == "unary":
        operand = value_of(tree[2], bindings)
        return (not operand) if tree[1] == "not" else bounded(-operand if tree[1] == "-" else operand)
    if form == "binary":
        return binary_value(tree[1], tree[2], tree[3], bindings)
    if form == "if":
        return value_of(tree[1] if value_of(tree[2], bindings) else tree[3], bindings)
    if form == "field":
        return value_of(("name", tree[1][1]), bindings)[tree[2]]
    if form == "call":
        return call_value(tree[1], tree[2], bindings)
    return value_of(tree[2], {"x": Lazy(tree[3], bindings)})
