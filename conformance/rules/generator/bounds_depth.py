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
    **{f"a nested chain of {operator}": (lambda operator: lambda depth: nested_chain(operator, ONE, depth))(operator)
       for operator in ("+", "-", "*", "/")},
    **{f"a nested chain of {operator}": (lambda operator, leaf: lambda depth: nested_chain(operator, leaf, depth))(
        operator, name(leaf)) for operator, leaf in (("and", "true"), ("or", "false"))},
    **{f"a comparison {operator} of a flat sum": (lambda operator: lambda depth: binary(operator, ONE, chain("+", ONE, depth - 2)))(operator)
       for operator in ("<", "<=", ">", ">=", "==", "!=")},
    "signs in an exponent": lambda depth: binary("**", lit("2"), nest(depth - 2, lambda tree: unary("-", tree), ONE)),
    "round of round": lambda depth: nest(depth - 1, lambda tree: call("round", tree, lit("0"), name("HALF_UP")), ONE),
    "utf16Length in a flat sum": lambda depth: chain("+", call("utf16Length", lit("'a'")), depth - 2),
}


def nested_chain(operator, leaf, depth):
    """`1 + (1 + (... 1))`: each level is an operator and parentheses, two levels of depth; an odd depth adds parentheses."""
    tree = nest((depth - 1) // 2, lambda inner: binary(operator, leaf, paren(inner)), leaf)
    return paren(tree) if depth_of(tree) < depth else tree


def require(holds, problem):
    """Stop the generator; unlike assert, this also holds under python3 -O."""
    if not holds:
        raise SystemExit(problem)


def forms():
    for label, form in FORMS.items():
        for depth in (MAX_DEPTH, MAX_DEPTH + 1):
            tree = form(depth)
            require(depth_of(tree) == depth, f"{label}: depth {depth_of(tree)}, not {depth}")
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
        for presence, answer in (("has", True), ("isNull", False)):
            test = text_of(chain("and" if answer else "or", call(presence, field(name("acc"), "a")), depth - 3))
            step = "{a: \"acc.a\", b: " + repr_text(test) + "}"
            text = fold_document("1", "{a: \"1\", b: \"true\"}", step, raw=True)
            yield kind_row(f"{presence} of a field of acc at depth {depth}", text, compiled, {"a": 1, "b": answer})


def repr_text(text):
    return document(text).split("result: ", 1)[1].rstrip("\n")


def fold_document(count, seed, step, finish=None, raw=False):
    parts = [("fold", repr_text(count)), ("seed", seed if raw else repr_text(seed)), ("step", step if raw else repr_text(step))]
    if finish is not None:
        parts.append(("finish", finish))
    return document(fold=parts)


def exact(item):
    return item if isinstance(item, bool) else Fraction(item)


def kind_row(label, text, compiled, value):
    answer = {name_: exact(item) for name_, item in value.items()} if isinstance(value, dict) else exact(value)
    return row(LAW, label, text, expected=answer if compiled else None, invalid=None if compiled else "compile")


def templates():
    """A call counts with its body written out: depth in the argument, in the body, or split between them."""
    for depth in (MAX_DEPTH, MAX_DEPTH + 1):
        for body_operators in (0, 1, 99, depth - 2):
            body = chain("+", X, body_operators)
            argument = chain("+", ONE, depth - 2 - body_operators)
            tree = template("t", body, argument)
            require(depth_of(tree) == depth, f"template: depth {depth_of(tree)}, not {depth}")
            label = f"a template call at depth {depth}, {body_operators} operators in the body"
            yield tree_row(LAW, label, tree, templates=[("t", text_of(body))])
        nested = nest((depth - 1) // 2, lambda inner: template("t", binary("+", X, ONE), inner), ONE)
        nested = paren(nested) if depth_of(nested) < depth else nested
        yield tree_row(LAW, f"nested template calls at depth {depth}", nested, templates=[("t", "x + 1")])
        hidden = template("t", ONE, chain("+", ONE, depth - 2))
        yield tree_row(LAW, f"a body that ignores x, with an argument of depth {depth - 1}", hidden, templates=[("t", "1")])
    hidden = document("t(1@pad@)", templates=[("t", "1")])
    yield row(LAW, "a body that ignores x, with an argument of 100000 levels", hidden, invalid="compile", pad=(" + 1", 100_000))
    body = text_of(chain("+", X, MAX_DEPTH - 1))
    yield tree_row(LAW, "a body of depth 200 is 201 with its call", template("t", chain("+", X, MAX_DEPTH - 1), ONE),
                   templates=[("t", body)])
    unused = document("1", templates=[("u", text_of(chain("+", X, 300)))])
    yield row(LAW, "a template that nothing calls, deeper than 200", unused, expected=Fraction(1))
    unused = document("1", templates=[("u", "x@pad@")])
    yield row(LAW, "a template that nothing calls, of 100000 levels", unused, expected=Fraction(1), pad=(" + 1", 100_000))


def huge():
    """Texts far past the bound must be refused at compile without a crash."""
    for size in HUGE:
        for label, unit in (("a flat sum", " + 1"), ("signs", "- "), ("not", "not ")):
            leaf = "1" if unit != "not " else "true"
            text = document("@pad@" + leaf if unit != " + 1" else "1@pad@")
            yield row(LAW, f"{label} of {size} levels", text, invalid="compile", pad=(unit, size))
    for size in HUGE:
        parentheses = "(" * size + "1" + ")" * size
        yield row(LAW, f"{size} levels of parentheses", document(parentheses), invalid="compile")
    for levels in (50, 51, HUGE[0]):
        nested = "{a: " * (levels - 2) + "\"1\"" + "}" * (levels - 2)
        text = f"r:\n  inputs: {{}}\n  result: {nested}\n"
        yield row(LAW, f"a document whose collections nest {levels} levels", text, invalid="compile")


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
