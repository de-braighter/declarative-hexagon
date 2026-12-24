"""The cases of W3 in BOUNDS.md: templates that read x several times, nested, lazy and in a fold."""
from fractions import Fraction

from bounds_row import document, nest, row, tree_row
from bounds_tree import MAX_DEPTH, X, binary, conditional, lit, name, paren, template, text_of

LAW = "W3"
A = name("a")
# Bodies, each with the depth it adds to its argument at one level of nesting.
BODIES = {
    "x + x": (binary("+", X, X), 2),
    "x + x + x": (binary("+", binary("+", X, X), X), 3),
    "x * x + x": (binary("+", binary("*", X, X), X), 3),
}


def nested(body, levels, leaf):
    return nest(levels, lambda inner: template("t", body, inner), leaf)


def written_out(body, levels, leaf):
    """The same rule with every call written out in parentheses, as W3 states the answer must equal."""
    return nest(levels, lambda inner: paren(substitute(body, paren(inner))), leaf)


def substitute(tree, argument):
    if tree == X:
        return argument
    return tuple(substitute(part, argument) if isinstance(part, tuple) else part for part in tree)


def nesting(chance):
    """Nested calls up to the depth bound; the old way would evaluate the innermost argument 2^n or 3^n times."""
    for label, (body, added) in BODIES.items():
        deepest = (MAX_DEPTH - 1) // added
        for levels in sorted({3, 5, 10, 14, 15, 30, 50, deepest}):
            fact = str(chance.randint(1, 10 ** 6))
            tree = nested(body, levels, A)
            yield tree_row(LAW, f"{levels} nested calls of {label}", tree, [("a", fact)], [("t", label)])
            if levels <= 5:
                yield tree_row(LAW, f"{levels} nested calls of {label}, written out", written_out(body, levels, A),
                               [("a", fact)])


def laziness():
    """An argument that fails counts only where the body reads it."""
    failing = binary("/", lit("1"), lit("0"))
    bodies = [
        ("0 if true else x", conditional(lit("0"), name("true"), X)),
        ("x if false else 0", conditional(X, name("false"), lit("0"))),
        ("x if true else 0", conditional(X, name("true"), lit("0"))),
        ("0 if false else x", conditional(lit("0"), name("false"), X)),
        ("true or x > 0", binary("or", name("true"), binary(">", X, lit("0")))),
        ("false or x > 0", binary("or", name("false"), binary(">", X, lit("0")))),
        ("1", lit("1")),
        ("x + x", binary("+", X, X)),
    ]
    for label, body in bodies:
        tree = template("t", body, failing)
        yield tree_row(LAW, f"the body {label} with an argument that fails", tree, templates=[("t", label)])
        yield tree_row(LAW, f"control: the body {label} with 1", template("t", body, lit("1")), templates=[("t", label)])
        yield tree_row(LAW, f"the body {label} with an argument that fails, written out",
                       paren(substitute(body, paren(failing))))


def folds():
    """A template inside a fold's step, called anew at each step with acc as its argument."""
    for count in (1, 10, 600):
        text = document(fold=[("fold", f'"{count}"'), ("seed", '"1"'), ("step", '"t(acc)"')], templates=[("t", "x + x")])
        yield row(LAW, f"t(acc) with the body x + x over {count} steps", text, expected=Fraction(2) ** count)
        text = document(fold=[("fold", f'"{count}"'), ("seed", '"1"'), ("step", '"(acc + acc)"')])
        yield row(LAW, f"t(acc) with the body x + x over {count} steps, written out", text, expected=Fraction(2) ** count)
    for levels, count in ((3, 10), (20, 20)):
        step = text_of(nested(binary("+", X, X), levels, name("acc")))
        text = document(fold=[("fold", f'"{count}"'), ("seed", '"1"'), ("step", f'"{step}"')], templates=[("t", "x + x")])
        yield row(LAW, f"{levels} nested calls in a step over {count} steps", text, expected=Fraction(2) ** (levels * count))
    squares = text_of(nested(binary("*", X, X), 1, name("acc")))
    text = document(fold=[("fold", '"20"'), ("seed", '"2"'), ("step", f'"{squares}"')], templates=[("t", "x * x")])
    yield row(LAW, "a squaring template over 20 steps passes the digit bound", text, invalid="evaluate")


def cases(chance):
    return [*nesting(chance), *laziness(), *folds()]
