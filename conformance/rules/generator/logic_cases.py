"""Cases of order and equality (L6), laziness (L7), text (L14) and the order of fields (L16)."""
import json

from case import case, facts_text
from draw import boolean_tree, fact_number, number_tree
from rules import Rule
from trees import text_literal

INPUTS = [("a", "number"), ("b", "number")]
EQUAL_FORMS = [("0.10", "0.1"), ("1", "1.000"), ("-0", "0"), ("2.5", "25E-1"), ("1E+3", "1000")]


def trichotomy(chance):
    """L6: exactly one of <, == and > holds, also for equal values written apart."""
    rows = []
    for index in range(TRICHOTOMY_DRAWS):
        pair = chance.choice(EQUAL_FORMS) if chance.random() < 0.3 else (fact_number(chance), fact_number(chance))
        record = {name: ("cmp", operation, ("in", "a"), ("in", "b")) for name, operation in
                  (("less", "<"), ("equal", "=="), ("greater", ">"))}
        row = case("L6", f"trichotomy {index}", Rule(INPUTS, record), facts_text(zip(("a", "b"), pair)))
        if "expected" in row and sum(row["expected"].values()) != 1:
            raise ValueError(f"trichotomy does not hold in the oracle: {row}")
        rows.append(row)
    return rows + converse_pairs(chance)


TRICHOTOMY_DRAWS = 60
CONVERSE_PAIRS = 20
CONVERSES = [("<", ">"), ("<=", ">="), ("==", "=="), ("!=", "!=")]


def converse_pairs(chance):
    """L6: x < y and y > x as two sides with one answer, also between an integer and a number (review 2, S3)."""
    rows = []
    inputs = [("a", "number"), ("n", "integer")]
    for index in range(CONVERSE_PAIRS):
        operation, converse = chance.choice(CONVERSES)
        facts = facts_text([("a", fact_number(chance)), ("n", str(chance.randint(-10**6, 10**6)))])
        left = ("cmp", operation, ("in", "a"), ("in", "n"))
        right = ("cmp", converse, ("in", "n"), ("in", "a"))
        rows.append(case("L6", f"converse {operation} {index}, left", Rule(inputs, left), facts))
        rows.append(case("L6", f"converse {operation} {index}, right", Rule(inputs, right), facts))
    return rows


REFUSED_COMPARISONS = [
    ("'a' == 1", "'a' == 'b'"), ("true < false", "true == false"), ("1 < 2 < 3", "1 < 2 and 2 < 3"),
    ("true == 1", "true == false"), ("'a' < 'b'", "'a' != 'b'"), ("1 == 2 == false", "(1 == 2) == false"),
    ("not 1", "not true"), ("1 and true", "true and true"), ("1 if 1 else 2", "1 if true else 2"),
    ("-true", "-1"),
]


REFUSED_COMPARISON_PAIRS = 100


def refused_comparisons(chance):
    """L6: what may not be ordered or compared is refused when the document is read; each has a control."""
    rows = []
    for index in range(REFUSED_COMPARISON_PAIRS):
        refused, control = REFUSED_COMPARISONS[index % len(REFUSED_COMPARISONS)]
        document = 'r:\n  inputs: {}\n  result: "' + refused + '"\n'
        rows.append(case("L6", f"refused comparison {refused} {index}", None, compile_invalid=True, document=document))
        rows.append(control_of(control, index))
    return rows


def control_of(source, index):
    """The control of a refused comparison, as a tree the oracle evaluates."""
    trees = {
        "'a' == 'b'": ("cmp", "==", ("str", (97,), "'a'"), ("str", (98,), "'b'")),
        "1 < 2": ("cmp", "<", ("num", "1"), ("num", "2")),
        "1 < 2 and 2 < 3": ("and", ("cmp", "<", ("num", "1"), ("num", "2")), ("cmp", "<", ("num", "2"), ("num", "3"))),
        "true == false": ("cmp", "==", ("bool", "true"), ("bool", "false")),
        "'a' != 'b'": ("cmp", "!=", ("str", (97,), "'a'"), ("str", (98,), "'b'")),
        "(1 == 2) == false": ("cmp", "==", ("cmp", "==", ("num", "1"), ("num", "2")), ("bool", "false")),
        "not true": ("not", ("bool", "true")),
        "true and true": ("and", ("bool", "true"), ("bool", "true")),
        "1 if true else 2": ("if", ("num", "1"), ("bool", "true"), ("num", "2")),
        "-1": ("neg", ("num", "1")),
    }
    return case("L6", f"control {source} {index}", Rule([], trees[source]))


FAILING = ("cmp", ">", ("fail",), ("num", "1"))


def laziness(chance):
    """L7: a branch that is not taken is never evaluated; the control takes it and fails."""
    rows = []
    for index in range(75):
        other = boolean_tree(chance, 3, ["a", "b"])
        number = number_tree(chance, 3, ["a", "b"])
        lazy, taken = chance.choice([
            (("and", ("bool", "false"), FAILING), ("and", ("bool", "true"), FAILING)),
            (("or", ("bool", "true"), FAILING), ("or", ("bool", "false"), FAILING)),
            (("if", other, ("bool", "true"), FAILING), ("if", other, ("bool", "false"), FAILING)),
            (("if", ("fail",), ("bool", "false"), number), ("if", ("fail",), ("bool", "true"), number)),
        ])
        facts = facts_text([("a", fact_number(chance)), ("b", fact_number(chance))])
        rows.append(case("L7", f"a branch not taken {index}", Rule(INPUTS, lazy), facts))
        rows.append(case("L7", f"the same branch taken {index}", Rule(INPUTS, taken), facts))
    return rows


# Texts as code units with the sources that write them: raw, by escapes, and outside the basic plane.
FACE = (0xD83D, 0xDE00)
TEXTS = [
    ((0x41,), ["'A'", '"A"', "'\\x41'", "'\\u0041'", "'\\U00000041'"]),
    (FACE, ["'\U0001F600'", "'\\U0001F600'", "'\\uD83D\\uDE00'", "'\\ud83d\\ude00'"]),
    ((0xD800,), ["'\\uD800'", "'\\ud800'"]),
    ((7, 11, 8, 12), ["'\\a\\v\\b\\f'", "'\\x07\\x0b\\x08\\x0c'"]),
    ((0x27, 0x22, 0x5C), ["'\\'\"\\\\'", '"\'\\"\\\\"']),
    ((0x9, 0xA, 0xD), ["'\\t\\n\\r'", "'\\u0009\\u000A\\u000D'"]),
    ((0xE9, 0x20AC), ["'\u00e9\u20ac'", "'\\u00E9\\u20AC'", "'\\xe9\\u20ac'"]),
    ((), ["''", '""']),
]
# A refused text literal, and its control that differs in one place, with the control's code units (review 2, M2).
REFUSED_TEXTS = [
    ("'\\q'", "'\\\\q'", (92, 113)), ("'\\u12'", "'\\u0012'", (0x12,)),
    ("'\\U00110000'", "'\\U0010FFFF'", (0xDBFF, 0xDFFF)), ("'abc", "'abc'", (97, 98, 99)),
    ("'\\x4g'", "'\\x4f'", (0x4F,)), ("'\\0'", "'0'", (48,)), ("'\\/'", "'/'", (47,)),
    ("'\\u{41}'", "'\\u0041'", (65,)),
]
DRAWN_TEXTS = 37
SPACE_PAIRS = 27
SPACES = ["\u001f", "\u001c", "\u3000", "\u2028", "\t"]
NOT_SPACES = ["\u00a0", "\u2007", "\u202f", "\ufeff", "\u200b"]


def texts(chance):
    """L14: the length in code units and the equality of texts written apart, and refused literals."""
    rows = []
    for index in range(DRAWN_TEXTS):
        units, sources = chance.choice(TEXTS)
        left, right = chance.choice(sources), chance.choice(sources)
        tree = {"length": ("len", text_literal(units, left)),
                "same": ("cmp", "==", text_literal(units, left), text_literal(units, right))}
        rows.append(case("L14", f"text {left} against {right} {index}", Rule([], tree)))
    for index, (source, control, units) in enumerate(REFUSED_TEXTS * 2):
        document = 'r:\n  inputs: {}\n  result: ' + json_scalar(f"utf16Length({source})") + "\n"
        rows.append(case("L14", f"refused literal {source} {index}", None, compile_invalid=True, document=document))
        rows.append(case("L14", f"control literal {control} {index}", Rule([], ("len", text_literal(units, control)))))
    for index in range(SPACE_PAIRS):
        rows.extend(space_cases(chance.choice(SPACES), chance.choice(NOT_SPACES), index))
    return rows


def space_cases(space, other, index):
    """White space that Java admits, a character it does not, and its control that has a plain space there."""
    tree = ("bin", "+", ("num", "1"), ("num", "2"))
    refused = f"r:\n  inputs: {{}}\n  result: {json_scalar('1' + other + '+ 2')}\n"
    return [spaced_case(space, index, tree),
            case("L14", f"no white space U+{ord(other):04X} {index}", None, compile_invalid=True, document=refused),
            case("L14", f"a plain space for U+{ord(other):04X} {index}", Rule([], tree),
                 document=f"r:\n  inputs: {{}}\n  result: {json_scalar('1 + 2')}\n")]


def json_scalar(text):
    """A double-quoted YAML scalar. Every character beyond ASCII is escaped, so both YAML readers see one text."""
    return json.dumps(text, ensure_ascii=True)


def spaced_case(space, index, tree):
    """A sum whose operands stand apart by a character that Java counts as white space."""
    document = f"r:\n  inputs: {{}}\n  result: {json_scalar('1' + space + '+' + space + '2')}\n"
    return case("L14", f"white space U+{ord(space):04X} {index}", Rule([], tree), document=document)


FIELD_NAMES = ["zeta", "alpha", "mid", "beta", "omega", "kappa", "delta"]


def field_order(chance):
    """L16: the fields of a record keep the order of the document."""
    rows = []
    for index in range(100):
        names = chance.sample(FIELD_NAMES, chance.randint(2, 4))
        record = {name: number_tree(chance, 3, ["a", "b"]) for name in names}
        facts = facts_text([("a", fact_number(chance)), ("b", fact_number(chance))])
        rows.append(case("L16", f"record of {', '.join(names)} {index}", Rule(INPUTS, record), facts))
    return rows
