"""Cases of documents refused when read (L13), reading facts (L15) and the bound of digits."""
from case import case, facts_text
from draw import fact_number
from rules import Rule

# A refused document, and a control that differs in one place and gives a value.
REFUSED_DOCUMENTS = [
    ('  inputs: {}\n  result: "missing + 1"', '  inputs: {}\n  result: "1 + 1"'),
    ('  inputs: {}\n  result: "unknown(3)"', '  inputs: {}\n  templates: {unknown: "x * 2"}\n  result: "unknown(3)"'),
    ("  inputs: {}\n  result: \"1 if true else 'a'\"", '  inputs: {}\n  result: "1 if true else 2"'),
    ('  inputs: {}\n  fold: "2"\n  seed: "0"\n  step: "acc > 0"', '  inputs: {}\n  fold: "2"\n  seed: "0"\n  step: "acc + 1"'),
    ('  inputs: {}\n  result: "1"\n  result: "2"', '  inputs: {}\n  result: "2"'),
    ('  inputs: {}\n  derive:\n    - d: "1"\n    - d: "2"\n  result: "d"', '  inputs: {}\n  derive:\n    - d: "1"\n    - e: "2"\n  result: "d"'),
    ('  inputs: {}\n  derive:\n    - x: "y"\n    - y: "1"\n  result: "x"', '  inputs: {}\n  derive:\n    - y: "1"\n    - x: "y"\n  result: "x"'),
    ("  inputs: {s: [Low, High]}\n  result: \"s == 'Lwo'\"", "  inputs: {s: [Low, High]}\n  result: \"s == 'Low'\""),
    ('  inputs: {acc: number}\n  result: "acc"', '  inputs: {total: number}\n  result: "total"'),
    ('  inputs: {}\n  guard: "1"\n  result: "1"', '  inputs: {}\n  guard: "1 > 0"\n  result: "1"'),
    ('  inputs: {a: number}\n  templates: {t: "a + x"}\n  result: "t(1)"', '  inputs: {a: number}\n  templates: {t: "x + x"}\n  result: "t(1)"'),
    ('  inputs: {}\n  result: "1E+3"', '  inputs: {}\n  result: "1000"'),
    ('  inputs: {}\n  result: ".5"', '  inputs: {}\n  result: "0.5"'),
    ('  inputs: {}\n  result: "5."', '  inputs: {}\n  result: "5.0"'),
    ('  inputs: {}\n  result: "1 +"', '  inputs: {}\n  result: "1 + 0"'),
    ('  inputs: {}\n  result: "(1"', '  inputs: {}\n  result: "(1)"'),
    ('  inputs: {}\n  result: "has(1)"', '  inputs: {}\n  result: "true"'),
    ('  inputs: {}\n  result: "round(1, 2)"', '  inputs: {}\n  result: "round(1, 2, HALF_EVEN)"'),
    ('  inputs: {}\n  result: "round(1, 2, HALF_DOWN)"', '  inputs: {}\n  result: "round(1, 2, HALF_UP)"'),
    ('  inputs: {a: list}\n  result: "1"', '  inputs: {a: integer}\n  result: "1"'),
    ('  inputs: {a: object}\n  result: "1"', '  inputs: {a: boolean}\n  result: "1"'),
    ('  inputs: {e: []}\n  result: "1"', '  inputs: {e: [A]}\n  result: "1"'),
    ('  inputs: {e: [A, A]}\n  result: "1"', '  inputs: {e: [A, B]}\n  result: "1"'),
    ('  inputs: {}\n  fold: "2"\n  seed: "0"', '  inputs: {}\n  fold: "2"\n  seed: "0"\n  step: "acc"'),
    ('  inputs: {}\n  result: "1"\n  finish: "acc"', '  inputs: {}\n  result: "1"'),
    ('  inputs: {}\n  fold: "true"\n  seed: "0"\n  step: "acc"', '  inputs: {}\n  fold: "0"\n  seed: "0"\n  step: "acc"'),
    ('  inputs: {}\n  result: "item"', '  inputs: {}\n  result: "1"'),
    ('  inputs: {}\n  result: "1 \u00a0+ 1"'.encode("ascii", "backslashreplace").decode(), '  inputs: {}\n  result: "1 + 1"'),
    ('  inputs: {}\n  returns: boolean\n  result: "1"', '  inputs: {}\n  returns: number\n  result: "1"'),
    ('  inputs: {}\n  result: "not 1 < 2 < 3"', '  inputs: {}\n  result: "not 1 < 2"'),
    # A template is checked where it is called; one that nothing calls is not (L13; review 2, S6).
    ('  inputs: {}\n  templates: {t: "missing + x"}\n  result: "t(1)"', '  inputs: {}\n  templates: {t: "missing + x"}\n  result: "1"'),
]


# The answer of each control, computed by hand from its small expression, and its facts where it has inputs.
CONTROL_ANSWERS = [2, 6, 1, 2, 2, 1, 1, True, 2, 1, 2, 1000, "1/2", 5, 1, 1, True, 1, 1, 1, 1, 1, 1, 0, 1, 0, 1,
                   2, 1, False, 1]
CONTROL_FACTS = {7: '{"s": "Low"}', 8: '{"total": 2}', 10: '{"a": 3}', 19: '{"a": 1}', 20: '{"a": true}',
                 21: '{"e": "A"}', 22: '{"e": "B"}'}


def refused_documents(chance):
    """L13: a document refused when it is read, and a control that differs in one place."""
    rows = []
    for index in range(100):
        number = index % len(REFUSED_DOCUMENTS)
        refused, control = REFUSED_DOCUMENTS[number]
        rows.append(case("L13", f"refused document {number}.{index}", None, compile_invalid=True,
                         document="r:\n" + refused + "\n"))
        rows.append(control_of(number, index, "r:\n" + control + "\n"))
    return rows


def control_of(number, index, document):
    """A control whose answer stands in CONTROL_ANSWERS."""
    answer = CONTROL_ANSWERS[number]
    expected = answer if isinstance(answer, bool) else {"$number": str(answer)}
    facts = CONTROL_FACTS.get(number, "{}")
    return case("L13", f"control of document {number}.{index}", None, facts, document=document, answer=expected)


def reading_facts(chance):
    """L15: a number fact keeps every digit and form of its JSON text."""
    rows = []
    for index in range(150):
        contract = "integer" if chance.random() < 0.3 else "number"
        value = chance.choice(["1E+3", "-0", "-0.0", "1E-0", "25E-2", "1.0", "123456789012345678901234567890.123456789"]
                           ) if chance.random() < 0.4 else fact_number(chance)
        rule = Rule([("a", contract)], ("bin", "*", ("in", "a"), ("num", "1")))
        rows.append(case("L15", f"the fact {value} as {contract} {index}", rule, facts_text([("a", value)])))
    return rows


BOUNDS = ["1E+1000", "1E+999", "0E+1001", "1E-1000", "1E-1001", "-1E+1000", "9" * 1000, "9" * 1001,
          "0." + "0" * 999 + "1", "0." + "0" * 1000 + "1", "1E+2147483647", "0E-1001",
          # The digits as written count, trailing zeros too; a zero is exempt, however large its exponent.
          "1." + "0" * 1001, "10E-1001", "1." + "0" * 999, "0E+999999999", "0E-999999999", "1E+2147483648"]


BOUND_LITERALS = 14


def digit_bounds(chance):
    """The bound of 1,000 digits before or after the point, for a fact and for a literal."""
    rows = []
    rule = Rule([("a", "number")], ("bin", "+", ("in", "a"), ("num", "0")))
    for index in range(len(BOUNDS) * 2):
        value = BOUNDS[index % len(BOUNDS)]
        rows.append(case("bounds", f"the fact {value[:20]} {index}", rule, facts_text([("a", value)])))
    long_literal = ("num", "9" * 1001)
    for index in range(BOUND_LITERALS):
        evaluated = index % 2 == 0
        test = ("bool", "true" if evaluated else "false")
        tree = ("if", ("bin", "+", long_literal, ("num", "1")), test, ("num", "0"))
        rows.append(case("bounds", f"a literal of 1,001 digits, {'evaluated' if evaluated else 'not evaluated'} {index}",
                         Rule([], tree)))
    return rows
