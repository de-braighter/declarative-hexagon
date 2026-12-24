"""The groups of JSONLOGIC.md §4 that judge only whether a document loads: grammar, operators and counts.

Each document's value is an array at the top, so a run that loads it answers a list or fails, and J5 and J4
refuse both at `evaluate`: the generator then needs no model of the library to state the class.
"""
from jsonlogic_grammar import OPERATORS, loads
from jsonlogic_lines import generator_line


def listed_class(document):
    return "evaluate" if loads(document) else "compile"


def listed(law, label, document):
    return generator_line(law, label, document, listed_class(document))


GRAMMAR_BASES = ['{"var":"x"}', '{"cat":["a","b"]}', '[1,2,3]', '"text"', '{"if":[true,"a","b"]}', '0',
                 '{"==":[1,1]}', 'null', '{"merge":[[1],[2]]}', '{"!":[false]}', 'true', '{"+":[1,2.5]}']
SPACES = [" ", "\t", "\n", "\r", "\f", "\u00a0", "\u2028", "\v", "\u0085", "\ufeff"]
TAILS = ["", " ", "\n", "x", "1", "//c", "/*c*/", "#c", ",", "]", "}", "{}", '"a"', "\u0000", ";"]
TEXTS = ['"a\\"b"', '"\\\\"', '"\\/"', '"\\b\\f\\n\\r\\t"', '"\\u0041\\u00e9"', '"\\uD83D\\uDE00"', '"\\ud800"',
         '"\\x"', "\"\\'\"", '"\\u12"', '"\\U0041"', '"a\u0001b"', '"a\nb"', '"a\u007fb"', '"a', "'a'",
         '"\\u004G"', '"\u0000"', '"\\\n"', '"\\"']
LITERALS = ["true", "false", "null", "TRUE", "True", "nul", "nulls", "truex", "-", "+1", "01", "1.", ".5", "1.e5",
            "1e", "1e+", "-0", "1E+5", "1e-5", "0x10", "NaN", "Infinity", "-Infinity", "1_000", "1.5.3", "--1"]
TOKEN_PLACES = ["[@]", '[{"cat":[@]}]', " [ @ ] ", "[1,@]"]


def token_lines():
    rows = []
    for token in TEXTS + LITERALS:
        for place in TOKEN_PLACES:
            rows.append(listed("J2", f"the token {token!r} in {place!r}", place.replace("@", token, 1)))
    return rows


def mutated(chance):
    base = chance.choice(GRAMMAR_BASES)
    cut = chance.randrange(len(base) + 1)
    space = chance.choice(SPACES)
    inner = base[:cut] + space + base[cut:]
    document = chance.choice([f"[{inner}]", f"{space}[{base}]{chance.choice(TAILS)}", f"[{base}]{chance.choice(TAILS)}"])
    return listed("J2", f"{base!r} with {space!r} and a tail", document)


def grammar(chance):
    rows = token_lines()
    while len(rows) < 330:
        rows.append(mutated(chance))
    return rows


OTHER_NAMES = ["log", "VAR", "Var", "custom", " var", "var ", "", "IF", "concat", "+ ", "\\u0076ar", "\\u002b",
               "sub\\u0073tr", "!==="]
OBJECTS = ["{}", '{"a":1}', '{"var":{}}', '{1:2}', '{"var" "x"}', '{"var"::"x"}', '{"var":"x",}', '{"var":"x"']


def operator_lines(name, chance):
    other = chance.choice(OPERATORS)
    return [listed("J2", f"the operator {name!r}", f'[{{"{name}":[]}}]'),
            listed("J2", f"{name!r} beside {other!r}", f'[{{"{name}":[1,2],"{other}":[1]}}]'),
            listed("J2", f"{name!r} twice", f'[{{"{name}":[1,2],"{name}":[1,2]}}]'),
            listed("J2", f"{name!r} with three arguments", f'[1,{{"{name}":[1,2,3]}}]')]


def operators(chance):
    rows = []
    for name in OPERATORS + OTHER_NAMES:
        rows.extend(operator_lines(name, chance))
    rows.extend(listed("J2", f"the object {text}", f"[{text}]") for text in OBJECTS)
    return rows


ITEMS = ['1', '"a"', "true", "null", "[1]"]
SINGLES = ['1', '"a"', "null", '{"var":"x"}', "[]"]


def counts(chance):
    rows = []
    for name in OPERATORS:
        for count in range(5):
            items = ",".join(chance.choice(ITEMS) for _ in range(count))
            rows.append(listed("J2", f"{name} with {count} arguments", f'[{{"{name}":[{items}]}}]'))
        single = chance.choice(SINGLES)
        rows.append(listed("J2", f"{name} with the argument {single}", f'[{{"{name}":{single}}}]'))
    return rows
