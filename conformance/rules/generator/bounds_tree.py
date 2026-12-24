"""Expression trees of BOUNDS.md: their text, their depth by the table of §3.2, and their value under W1.

A tree is a tuple whose first item names its form. The oracle evaluates it with Python's fractions and
counts the digits of every number that an operation yields. It shares no code with either build.
"""
import math
import sys
from fractions import Fraction

from exact import power, refuse

MAX_NUMBER_DIGITS = 10_000
MAX_DEPTH = 200
LOG_TWO = math.log10(2)

sys.setrecursionlimit(20_000)
sys.set_int_max_str_digits(0)


def lit(text):
    return ("lit", text)


def name(text):
    return ("name", text)


X = ("x",)


def paren(tree):
    return ("paren", tree)


def unary(operator, tree):
    return ("unary", operator, tree)


def binary(operator, left, right):
    return ("binary", operator, left, right)


def conditional(then, test, otherwise):
    return ("if", then, test, otherwise)


def field(tree, label):
    return ("field", tree, label)


def call(operation, *arguments):
    return ("call", operation, arguments)


def template(label, body, argument):
    """A call of the template `label`, whose body is a tree in which X stands for the argument."""
    return ("template", label, body, argument)


def text_of(tree):
    """The text of a tree as a person writes it, with the parentheses that a paren node holds."""
    form = tree[0]
    if form in ("lit", "name"):
        return tree[1]
    if form == "x":
        return "x"
    if form == "paren":
        return "(" + text_of(tree[1]) + ")"
    if form == "unary":
        return tree[1] + " " + text_of(tree[2])
    if form == "binary":
        return f"{text_of(tree[2])} {tree[1]} {text_of(tree[3])}"
    if form == "if":
        return f"{text_of(tree[1])} if {text_of(tree[2])} else {text_of(tree[3])}"
    if form == "field":
        return f"{text_of(tree[1])}.{tree[2]}"
    if form == "call":
        return f"{tree[1]}({', '.join(text_of(argument) for argument in tree[2])})"
    return f"{tree[1]}({text_of(tree[3])})"


def depth_of(tree, argument_depth=1):
    """The depth of BOUNDS.md §3.2; inside a template's body, X has the depth of the call's argument.
    A call is one level deeper than its argument and than its body, so a body that ignores x hides nothing."""
    form = tree[0]
    if form in ("lit", "name"):
        return 1
    if form == "x":
        return argument_depth
    if form in ("paren", "unary", "field"):
        return 1 + depth_of(tree[2] if form == "unary" else tree[1], argument_depth)
    if form in ("binary", "if"):
        return 1 + max(depth_of(part, argument_depth) for part in tree[2 if form == "binary" else 1:])
    if form == "call":
        return 1 + max(depth_of(argument, argument_depth) for argument in tree[2])
    argument = depth_of(tree[3], argument_depth)
    return 1 + max(argument, depth_of(tree[2], argument))


def digit_count(integer):
    """The decimal digits of an integer, from its bit length where that decides, else exactly."""
    bits = abs(integer).bit_length()
    lowest = math.floor((bits - 1) * LOG_TWO) + 1 if bits else 1
    highest = math.floor(bits * LOG_TWO) + 1
    if lowest > MAX_NUMBER_DIGITS + 1 or highest <= MAX_NUMBER_DIGITS:
        return lowest
    return len(str(abs(integer)))


def bounded(number):
    """W1: a number beyond 10,000 digits in numerator or denominator is invalid at evaluate."""
    if digit_count(number.numerator) > MAX_NUMBER_DIGITS or digit_count(number.denominator) > MAX_NUMBER_DIGITS:
        refuse("number beyond 10000 digits")
    return number


def bounded_power(base, exponent):
    """A power within W1; it is computed only when its size leaves it in doubt, as a build may."""
    count = int(exponent) if isinstance(exponent, Fraction) and exponent.denominator == 1 else None
    if count is not None and base != 0 and abs(count) <= 600:
        for part in (base.numerator, base.denominator):
            if (abs(part).bit_length() - 1) * abs(count) * LOG_TWO > MAX_NUMBER_DIGITS + 1:
                refuse("number beyond 10000 digits")
    return bounded(power(base, exponent))
