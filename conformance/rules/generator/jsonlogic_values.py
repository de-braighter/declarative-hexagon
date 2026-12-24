"""The groups of JSONLOGIC.md §4 whose class follows from J1, J3 and J5 on documents that the library cannot
answer in two ways: a literal, `var` of one input, `!` and arrays. contracts, nesting, numbers and facts."""
from fractions import Fraction

from jsonlogic_grammar import loads
from jsonlogic_java import fact_double, is_safe_literal, literal_parts
from jsonlogic_lines import generator_line

TYPES = ["string", "number", "integer", "boolean", "array", "object"]
SCALARS = TYPES[:4]
SAMPLE_FACTS = {"string": ('"a"', "a"), "number": ("1.5", Fraction(3, 2)), "integer": ("2", Fraction(2)),
                "boolean": ("true", True)}


def is_scalar(typed):
    return typed.rstrip("?") in SCALARS


def accepts(typed, value):
    """Whether a scalar type accepts a value, as a rule's type does."""
    if value is None:
        return typed.endswith("?")
    kind = typed.rstrip("?")
    if kind == "string":
        return isinstance(value, str)
    if kind == "boolean":
        return isinstance(value, bool)
    if isinstance(value, bool) or not isinstance(value, Fraction):
        return False
    return kind == "number" or value.denominator == 1


def run_class(types, value):
    """compile when a type is no scalar, else value when the result's type accepts the value."""
    if not all(is_scalar(typed) for typed in types):
        return "compile"
    return "value" if accepts(types[-1], value) else "evaluate"


def contract_lines(typed, other):
    kind = typed.rstrip("?")
    fact_text, fact = SAMPLE_FACTS.get(kind, ("null", None))
    null_class = "value" if typed.endswith("?") else "evaluate"
    two_class = run_class([typed, other, "string"], "a")
    if two_class == "value" and not (typed.endswith("?") and other.endswith("?")):
        two_class = "evaluate"
    return [
        generator_line("J1", f"an input of type {typed}", '{"var":"x"}', run_class([typed, typed], fact),
                       inputs={"x": typed}, returns=typed, facts=[("x", fact_text)]),
        generator_line("J1", f"a result of type {typed}", '"a"', run_class([typed], "a"), returns=typed),
        generator_line("J1", f"inputs of types {typed} and {other}, both null", '"a"', two_class,
                       inputs={"x": typed, "y": other}, facts=[("x", "null"), ("y", "null")]),
        generator_line("J1", f"a null fact of type {typed}", '{"var":"x"}',
                       "compile" if not is_scalar(typed) else null_class,
                       inputs={"x": typed}, returns="string?", facts=[("x", "null")]),
    ]


def contracts(chance):
    rows = []
    for type_name in TYPES:
        for nullable in ("", "?"):
            other = chance.choice(TYPES) + chance.choice(("", "?"))
            rows.extend(contract_lines(type_name + nullable, other))
    return rows


def nested(depth, form):
    """Arrays, `!` or `!` over an array, nested `depth` levels; the innermost holds a literal."""
    if form == "array":
        return "[" * depth + "]" * depth
    if form == "operator":
        return '{"!":' * depth + "1" + "}" * depth
    half = depth // 2
    inner = "[1]" if depth % 2 == 1 else "1"
    return '{"!":[' * half + inner + "]}" * half


def nesting_line(depth, form):
    document = nested(depth, form)
    loaded_class = "evaluate" if form == "array" else "value"
    answer_class = loaded_class if loads(document) else "compile"
    return generator_line("J2", f"{form} nested {depth} levels", document, answer_class, returns="boolean")


def nesting(chance):
    rows = [nesting_line(depth, form) for depth in (2, 128, 253, 254, 255, 256, 257, 300, 511, 1000, 5000)
            for form in ("array", "operator", "mixed")]
    for _ in range(8):
        depth = chance.randrange(250, 262)
        document = "[" * depth + "1" + "]" * depth
        rows.append(generator_line("J2", f"a number inside {depth} arrays", document,
                                   "evaluate" if loads(document) else "compile", returns="boolean"))
    return rows
