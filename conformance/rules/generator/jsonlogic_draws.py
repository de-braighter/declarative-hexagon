"""The groups whose oracle is Java (JSONLOGIC.md §4): operations, compositions and repeats.

The generator draws documents within the bounds of §4 and leaves the answer to Java's provider."""
import json

from jsonlogic_grammar import OPERATORS, loads
from jsonlogic_lines import line

MAX_DEPTH = 6
MAX_ITERATIONS = 2
MAX_ITEMS = 8
MAX_TEXT = 40
ITERATING = ("map", "filter", "reduce", "all", "some", "none")
DRAWN_OPERATORS = [name for name in OPERATORS if name != "var"]
NUMBER_TEXTS = ["1", " 2 ", "-3", "+4", "1.5", "1.", ".5", "1e3", "1E-2", "0x1p3", "0x1.8p1", "2d", "3F", "NaN",
                "Infinity", "-Infinity", "", " ", "0", "-0", "\u00001", "1_0", "0x10", "abc", "true", "1,5"]
TEXTS = ["a", "b", "ab", "abc", "x", "true", "false", "null", "\u00e9", "\ud83d\ude00", "a.b", "0"]
NUMBERS = ["0", "-0", "1", "-1", "2", "3", "0.1", "0.2", "1.5", "-2.5", "10", "100", "1e3", "4.9e-324",
           "10000000", "0.0001", "9007199254740991", "2147483647", "-2147483648", "1e10"]
SPECIALS = ['{"/":[0,0]}', '{"/":[1,0]}', '{"/":[-1,0]}', '{"*":[-1,0]}']
RESULT_TYPES = ["string?", "number?", "boolean?", "integer"]
SCALAR_TYPES = ["string", "number", "integer", "boolean"]


def text_literal(chance):
    return json.dumps(chance.choice(TEXTS + NUMBER_TEXTS)[:MAX_TEXT], ensure_ascii=True)


def scalar(chance, names):
    pick = chance.random()
    if pick < 0.35:
        return chance.choice(NUMBERS)
    if pick < 0.65:
        return text_literal(chance)
    if pick < 0.75:
        return chance.choice(["true", "false", "null"])
    if pick < 0.85:
        return chance.choice(SPECIALS)
    if names:
        return json.dumps({"var": chance.choice(names)})
    return chance.choice(NUMBERS)


def literal(chance, names):
    """A scalar, a fact, or a list of at most eight scalars."""
    if chance.random() < 0.85:
        return scalar(chance, names)
    items = ",".join(scalar(chance, names) for _ in range(chance.randrange(MAX_ITEMS + 1)))
    return f"[{items}]"


def count_for(name, chance):
    fixed = {"==": 2, "!=": 2, "===": 2, "!==": 2, "map": 2, "filter": 2, "all": 2, "some": 2, "none": 2,
             "reduce": 3}
    if name in fixed:
        return fixed[name]
    if name == "substr":
        return chance.choice([2, 3])
    if name == "missing_some":
        return chance.choice([2, 3])
    least = 1 if name in ("and", "or") else 0
    return chance.randrange(least, 5)


def operation(chance, names, depth, iterations, name=None):
    name = name or chance.choice(DRAWN_OPERATORS)
    if name in ITERATING and iterations >= MAX_ITERATIONS:
        name = chance.choice([other for other in DRAWN_OPERATORS if other not in ITERATING])
    inner = iterations + (1 if name in ITERATING else 0)
    arguments = [expression(chance, names, depth + 1, inner) for _ in range(count_for(name, chance))]
    if name in ITERATING and chance.random() < 0.6:
        arguments[1] = json.dumps({"var": chance.choice(["", "current", "accumulator", "0"])})
    return '{"%s":[%s]}' % (name, ",".join(arguments))


def expression(chance, names, depth=0, iterations=0):
    if depth >= MAX_DEPTH or chance.random() < 0.45:
        return literal(chance, names)
    return operation(chance, names, depth, iterations)


def facts_of(chance, names):
    inputs, facts = {}, []
    for name in names:
        typed = chance.choice(SCALAR_TYPES) + chance.choice(["", "?"])
        inputs[name] = typed
        facts.append((name, fact_text(chance, typed)))
    return inputs, facts


def fact_text(chance, typed):
    if typed.endswith("?") and chance.random() < 0.2:
        return "null"
    kind = typed.rstrip("?")
    if kind == "string":
        return text_literal(chance)
    if kind == "boolean":
        return chance.choice(["true", "false"])
    if kind == "integer":
        return chance.choice(["0", "-0", "1", "2", "-7", "10000000", "9007199254740991"])
    return chance.choice(NUMBERS[:16])


def drawn_lines(law, label, document, inputs, facts):
    return [line(law, f"{label} as {returns}", document, inputs=inputs, returns=returns, facts=facts)
            for returns in RESULT_TYPES]


def operations(chance):
    rows = []
    for index in range(400):
        name = DRAWN_OPERATORS[index % len(DRAWN_OPERATORS)]
        names = ["x", "y"][: chance.randrange(3)]
        inputs, facts = facts_of(chance, names)
        document = operation(chance, names, 0, 0, name)
        if loads(document):
            rows += drawn_lines("J4", f"{name} drawn {index}", document, inputs, facts)
    return rows


def compositions(chance):
    rows = []
    while len(rows) < 800:
        names = ["a", "b", "c", "d"][: chance.randrange(2, 5)]
        inputs, facts = facts_of(chance, names)
        document = operation(chance, names, 0, 0)
        if loads(document):
            rows += drawn_lines("J5", f"composition {len(rows) // 4}", document, inputs, facts)
    return rows


def repeats(chance, earlier):
    rows = []
    for row in chance.sample(earlier, 50):
        repeated = {**row, "law": "J6", "label": f"twice: {row['label']}", "runs": 2}
        rows.append(repeated)
    return rows
