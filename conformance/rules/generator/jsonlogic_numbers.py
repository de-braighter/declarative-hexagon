"""The groups numbers and facts of JSONLOGIC.md §4: number literals of the document (§3.1, Q3) and facts (J3).

A literal alone answers its own double, which §3.1 lets through only when it is that double's decimal, so its
class follows from §3.1 and the result's type alone; a fact read by `var` alike from J3."""
from decimal import Decimal
from fractions import Fraction

from jsonlogic_java import fact_double, is_safe_literal, java_text
from jsonlogic_lines import generator_line
from jsonlogic_values import accepts

LIMIT = 2 ** 53
NEAR = ["0.1", "0.2", "0.3", "0.30000000000000004", "0.1000000000000000055511151231257827", "0.10000000000000001",
        "0.100", "1.0", "1.5", "2.675", "1e23", "1E23", "9.999999999999999e22", "1e22", "123456789012345678",
        "5e-324", "4.9e-324", "4.9E-324", "2.2250738585072014E-308", "1.7976931348623157e308", "1.8e308",
        "1e308", "1e309", "1e-400", "-0", "-0.0", "0e10", "0E-10", "0.0e2147483647", "0e2147483648",
        "0e2147483649", "0e-2147483648", "0e-2147483647", "0.00e-2147483646", "1e-2147483648", "10e2147483647"]


def integer_texts():
    texts = []
    for offset in (-2, -1, 0, 1, 2):
        texts += [str(LIMIT + offset), str(-(LIMIT + offset)), f"{LIMIT + offset}.0", f"{LIMIT + offset}e0"]
    return texts


def exact_of(text):
    return Fraction(Decimal(text))


def literal_class(text, returns):
    if not is_safe_literal(text):
        return "compile"
    return "value" if accepts(returns, exact_of(text)) else "evaluate"


def drawn_literal(chance):
    """A decimal near a drawn double: its own Java text, or that text with one more digit, which is no double's."""
    value = chance.choice([chance.random() * 10 ** chance.randrange(-30, 30), float(chance.randrange(1, 10 ** 17)),
                           chance.randrange(1, 10 ** 6) / 2 ** chance.randrange(1, 60)])
    text = java_text(value)
    if "E" in text:
        text = text.replace("E", chance.choice(["e", "E"]))
    elif chance.random() < 0.4:
        text += chance.choice(["0", "1", "9", "00001"])
    return ("-" if chance.random() < 0.3 else "") + text


def numbers(chance):
    texts = NEAR + integer_texts()
    while len(texts) < 160:
        texts.append(drawn_literal(chance))
    rows = []
    for text in texts:
        for returns in ("number", "integer"):
            rows.append(generator_line("J2", f"the literal {text} as {returns}", text, literal_class(text, returns),
                                       returns=returns))
    return rows


FACT_NUMBERS = NEAR[:20] + ["-0", "0", "-0.0", "1e0", "2", "-7", "2.5"] + integer_texts()[:12]
FRACTIONS = ["1/3", "2/3", "1/10", "-1/8", "7/2", "1/1024", "5"]


def number_fact_class(exact, typed):
    """J3 lets a fact through only as its double's decimal, which `var` then answers unchanged (J5)."""
    return "value" if fact_double(exact) is not None and accepts(typed, exact) else "evaluate"


def number_fact_lines(text, exact, raw):
    rows = []
    for typed in ("number", "integer", "number?", "string"):
        answer = number_fact_class(exact, typed) if typed != "string" else "evaluate"
        rows.append(generator_line("J3", f"the fact {text} as {typed}", '{"var":"x"}', answer,
                                   inputs={"x": typed}, returns=typed, facts=[("x", raw)]))
    return rows


def other_fact_lines():
    one = {"x": "string"}
    return [
        generator_line("J3", "a missing fact", '{"var":"x"}', "evaluate", inputs=one),
        generator_line("J3", "a missing nullable fact", '{"var":"x"}', "evaluate", inputs={"x": "string?"},
                       returns="string?"),
        generator_line("J3", "an extra fact", '{"var":"x"}', "evaluate", inputs=one,
                       facts=[("x", '"a"'), ("y", '"b"')]),
        generator_line("J3", "a fact with no input", '"a"', "evaluate", facts=[("y", "1")]),
        generator_line("J3", "a boolean fact as text", '{"var":"x"}', "evaluate", inputs=one, facts=[("x", "true")]),
        generator_line("J3", "a text fact as boolean", '{"var":"x"}', "evaluate", inputs={"x": "boolean"},
                       returns="boolean", facts=[("x", '"true"')]),
        generator_line("J3", "a list fact", '{"var":"x"}', "evaluate", inputs=one, facts=[("x", '["a"]')]),
        generator_line("J3", "an object fact", '{"var":"x"}', "evaluate", inputs=one, facts=[("x", '{"a":1}')]),
        generator_line("J3", "a null fact, not nullable", '{"var":"x"}', "evaluate", inputs=one,
                       facts=[("x", "null")]),
        generator_line("J3", "a text fact", '{"var":"x"}', "value", inputs=one, facts=[("x", '"\\u00e9 b"')]),
    ]


def facts(chance):
    rows = other_fact_lines()
    for text in FACT_NUMBERS:
        rows.extend(number_fact_lines(text, exact_of(text), text))
    for text in FRACTIONS:
        exact = Fraction(text)
        rows.extend(number_fact_lines(text, exact, '{"$number": "%s"}' % text))
    while len(rows) < 310:
        text = drawn_literal(chance)
        rows.extend(number_fact_lines(text, exact_of(text), text))
    return rows
