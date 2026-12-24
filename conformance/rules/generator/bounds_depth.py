"""The cases of W2 in BOUNDS.md: every form and every kind of text at depth 200 and at 201."""
from fractions import Fraction

from bounds_row import answer_of, document, nest, row, tree_row
from bounds_tree import (MAX_DEPTH, X, binary, call, conditional, depth_of, field, lit, name, paren, template,
                         text_of, unary)

LAW = "W2"
ONE = lit("1")
HUGE = (10_000, 100_000)


def chain(operator, leaf, length):
    """A flat chain such as `1 + 1 + 1`, left-associative, of `length` operators."""
    return nest(length, lambda tree: binary(operator, tree, leaf), leaf)


def right_chain(operator, leaf, length):
    """A right-associative chain such as `1 ** 1 ** 1`."""
    return nest(length, lambda tree: binary(operator, leaf, tree), leaf)


# Each form as a function of the depth it must reach, so each yields a tree of exactly that depth.
FORMS = {
    "parentheses": lambda depth: nest(depth - 1, paren, ONE),
    "signs -": lambda depth: nest(depth - 1, lambda tree: unary("-", tree), ONE),
    "signs +": lambda depth: nest(depth - 1, lambda tree: unary("+", tree), ONE),
    "not": lambda depth: nest(depth - 1, lambda tree: unary("not", tree), name("true")),
    "a flat sum": lambda depth: chain("+", ONE, depth - 1),
    "a flat difference": lambda depth: chain("-", ONE, depth - 1),
    "a flat product": lambda depth: chain("*", ONE, depth - 1),
    "a flat quotient": lambda depth: chain("/", ONE, depth - 1),
    "a flat and": lambda depth: chain("and", name("true"), depth - 1),
    "a flat or": lambda depth: chain("or", name("false"), depth - 1),
    "a chain of powers": lambda depth: right_chain("**", ONE, depth - 1),
    "a chain of conditionals": lambda depth: nest(depth - 1, lambda tree: conditional(ONE, name("false"), tree), lit("2")),
    "a nested sum on the right": lambda depth: nested_sum(depth),
    "a comparison of a flat sum": lambda depth: binary("<", ONE, chain("+", ONE, depth - 2)),
    "round of round": lambda depth: nest(depth - 1, lambda tree: call("round", tree, lit("0"), name("HALF_UP")), ONE),
    "utf16Length in a flat sum": lambda depth: chain("+", call("utf16Length", lit("'a'")), depth - 2),
}


def nested_sum(depth):
    """`1 + (1 + (... 1))`: each level is a sum and parentheses, so two levels of depth; an odd depth adds parentheses."""
    tree = nest((depth - 1) // 2, lambda inner: binary("+", ONE, paren(inner)), ONE)
    return paren(tree) if depth_of(tree) < depth else tree


def forms():
    for label, form in FORMS.items():
        for depth in (MAX_DEPTH, MAX_DEPTH + 1):
            tree = form(depth)
            assert depth_of(tree) == depth, (label, depth, depth_of(tree))
            yield tree_row(LAW, f"{label} at depth {depth}", tree)


def kinds():
    """Each kind of text that the compiler parses, at 200 and at 201."""
    for depth in (MAX_DEPTH, MAX_DEPTH + 1):
        number = text_of(chain("+", ONE, depth - 1))
        truth = text_of(chain("and", name("true"), depth - 1))
        accumulated = text_of(chain("+", name("acc"), depth - 1))
        compiled = depth <= MAX_DEPTH
        yield kind_row(f"a guard at depth {depth}", document("1", guard=truth), compiled, 1)
        yield kind_row(f"a derivation at depth {depth}", document("d", derive=[("d", repr_text(number))]), compiled, depth)
        yield kind_row(f"a field of a result at depth {depth}", document({"a": number, "b": "1"}), compiled, {"a": depth, "b": 1})
        yield kind_row(f"the count of a fold at depth {depth}", fold_document(number, "0", "acc + 1"), compiled, depth)
        yield kind_row(f"the seed of a fold at depth {depth}", fold_document("1", number, "acc"), compiled, depth)
        yield kind_row(f"the step of a fold at depth {depth}", fold_document("1", "1", accumulated), compiled, depth)
        record_step = text_of(chain("+", field(name("acc"), "a"), depth - 2))
        record = fold_document("1", "{a: \"1\"}", "{a: " + repr_text(record_step) + "}", raw=True)
        yield kind_row(f"a field of acc in a step at depth {depth}", record, compiled, {"a": depth - 1})
        finish = fold_document("1", "1", "acc", finish="{r: " + repr_text(accumulated) + "}")
        yield kind_row(f"a field of a finish at depth {depth}", finish, compiled, {"r": depth})


def repr_text(text):
    return document(text).split("result: ", 1)[1].rstrip("\n")


def fold_document(count, seed, step, finish=None, raw=False):
    parts = [("fold", repr_text(count)), ("seed", seed if raw else repr_text(seed)), ("step", step if raw else repr_text(step))]
    if finish is not None:
        parts.append(("finish", finish))
    return document(fold=parts)


def kind_row(label, text, compiled, value):
    answer = {name_: Fraction(item) for name_, item in value.items()} if isinstance(value, dict) else Fraction(value)
    return row(LAW, label, text, expected=answer if compiled else None, invalid=None if compiled else "compile")


def templates():
    """A call counts with its body written out: depth in the argument, in the body, or split between them."""
    for depth in (MAX_DEPTH, MAX_DEPTH + 1):
        for body_operators in (0, 1, 99, depth - 2):
            body = chain("+", X, body_operators)
            argument = chain("+", ONE, depth - 2 - body_operators)
            tree = template("t", body, argument)
            assert depth_of(tree) == depth, (depth, body_operators, depth_of(tree))
            label = f"a template call at depth {depth}, {body_operators} operators in the body"
            yield tree_row(LAW, label, tree, templates=[("t", text_of(body))])
        nested = nest((depth - 1) // 2, lambda inner: template("t", binary("+", X, ONE), inner), ONE)
        nested = paren(nested) if depth_of(nested) < depth else nested
        yield tree_row(LAW, f"nested template calls at depth {depth}", nested, templates=[("t", "x + 1")])
    body = text_of(chain("+", X, MAX_DEPTH - 1))
    yield tree_row(LAW, "a body of depth 200 is 201 with its call", template("t", chain("+", X, MAX_DEPTH - 1), ONE),
                   templates=[("t", body)])
    unused = document("1", templates=[("u", text_of(chain("+", X, 300)))])
    yield row(LAW, "a template that nothing calls, deeper than 200", unused, expected=Fraction(1))


def huge():
    """Texts far past the bound must be refused at compile without a crash."""
    for size in HUGE:
        for label, unit in (("a flat sum", " + 1"), ("signs", "- "), ("not", "not ")):
            leaf = "1" if unit != "not " else "true"
            text = document("@pad@" + leaf if unit != " + 1" else "1@pad@")
            yield row(LAW, f"{label} of {size} levels", text, invalid="compile", pad=(unit, size))
    parentheses = "(" * HUGE[0] + "1" + ")" * HUGE[0]
    yield row(LAW, f"{HUGE[0]} levels of parentheses", document(parentheses), invalid="compile")
    nested = "{a: " * HUGE[0] + "1" + "}" * HUGE[0]
    yield row(LAW, f"YAML nested {HUGE[0]} levels", f"r:\n  inputs: {{}}\n  result: \"1\"\nq: {nested}\n", invalid="compile")


# Wrappers that keep a numeric tree printable without new parentheses, with the depth each adds.
WRAPPERS = [
    (1, paren),
    (2, lambda tree: unary("-", paren(tree))),
    (1, lambda tree: binary("+", tree, ONE)),
    (2, lambda tree: binary("*", paren(tree), lit("2"))),
    (1, lambda tree: call("round", tree, lit("0"), name("HALF_EVEN"))),
    (2, lambda tree: paren(conditional(tree, name("true"), ONE))),
    (2, lambda tree: binary("+", ONE, paren(tree))),
]


def mixed(chance, depth):
    """A drawn mix of forms of exactly the given depth."""
    tree = ONE
    while depth_of(tree) < depth:
        room = depth - depth_of(tree)
        added, wrap = chance.choice([wrapper for wrapper in WRAPPERS if wrapper[0] <= room])
        tree = wrap(tree)
    return tree


def drawn(chance):
    for index in range(25):
        for depth in (MAX_DEPTH, MAX_DEPTH + 1):
            yield tree_row(LAW, f"drawn mix {index} at depth {depth}", mixed(chance, depth))


def cases(chance):
    return [*forms(), *kinds(), *templates(), *huge(), *drawn(chance)]
