"""Graphs of rules for COMPOSITIONS.md: drawing, writing as documents, and the oracle that runs them.

A graph is a list of rules in dependency order. A rule reads facts and the results of earlier rules.
The oracle evaluates its own trees with exact fractions; it reads no rule text and shares no code with either build.
"""
from fractions import Fraction

KINDS = ("integer", "number")


class Failed(Exception):
    """A rule that fails when it runs: a false guard, a division by zero or a broken contract."""


def term(name, coefficient):
    return {"op": "term", "name": name, "coefficient": coefficient}


def sum_of(terms, constant):
    return {"op": "sum", "terms": terms, "constant": constant}


def quotient(top, bottom):
    return {"op": "quotient", "top": top, "bottom": bottom}


def scaled(coefficient, tree):
    """`coefficient` times a whole tree: a dependency's body written in place of its name."""
    return {"op": "scaled", "coefficient": coefficient, "tree": tree}


def substituted(tree, name, body):
    """The tree with every term of `name` replaced by its coefficient times `body`; choices keep their test."""
    op = tree["op"]
    if op == "term":
        return scaled(tree["coefficient"], body) if tree["name"] == name else tree
    if op == "sum":
        return sum_of([substituted(part, name, body) for part in tree["terms"]], tree["constant"])
    if op == "quotient":
        return quotient(substituted(tree["top"], name, body), substituted(tree["bottom"], name, body))
    if op == "scaled":
        return scaled(tree["coefficient"], substituted(tree["tree"], name, body))
    raise ValueError("a choice is not substituted")


def choice(test_name, limit, then, otherwise):
    """`then if test_name > limit else otherwise`: lazy within the rule, as docs/rules.md states."""
    return {"op": "choice", "name": test_name, "limit": limit, "then": then, "otherwise": otherwise}


def text_of(tree):
    """The expression text of a tree. Coefficients, constants, the operands of a quotient and the branches of a
    conditional stand in parentheses; the terms of a sum stand bare, so a product binds tighter than a sum."""
    op = tree["op"]
    if op == "term":
        return f"({tree['coefficient']}) * {tree['name']}" if tree["coefficient"] != 1 else tree["name"]
    if op == "sum":
        parts = [text_of(part) for part in tree["terms"]] + [f"({tree['constant']})"]
        return " + ".join(parts)
    if op == "quotient":
        return f"({text_of(tree['top'])}) / ({text_of(tree['bottom'])})"
    if op == "scaled":
        return f"({tree['coefficient']}) * ({text_of(tree['tree'])})"
    return f"({text_of(tree['then'])}) if {tree['name']} > ({tree['limit']}) else ({text_of(tree['otherwise'])})"


def value_of(tree, scope):
    """The exact value of a tree in a scope of fractions; a division by zero fails."""
    op = tree["op"]
    if op == "term":
        return tree["coefficient"] * scope[tree["name"]]
    if op == "sum":
        return sum((value_of(part, scope) for part in tree["terms"]), Fraction(tree["constant"]))
    if op == "quotient":
        bottom = value_of(tree["bottom"], scope)
        if bottom == 0:
            raise Failed("division by zero")
        return value_of(tree["top"], scope) / bottom
    if op == "scaled":
        return tree["coefficient"] * value_of(tree["tree"], scope)
    branch = tree["then"] if scope[tree["name"]] > tree["limit"] else tree["otherwise"]
    return value_of(branch, scope)


def rule(name, inputs, body, returns, guard=None):
    """A rule: its inputs as (name, kind) in order, a numeric body, a declared return kind or None, and a guard
    `name > limit` or None."""
    return {"name": name, "inputs": inputs, "body": body, "returns": returns, "guard": guard}


def rule_text(item):
    inputs = ", ".join(f"{name}: {kind}" for name, kind in item["inputs"])
    lines = [f"{item['name']}:", f"  inputs: {{{inputs}}}"]
    if item["guard"] is not None:
        lines.append(f"  guard: {item['guard'][0]} > ({item['guard'][1]})")
    if item["returns"] is not None:
        lines.append(f"  returns: {item['returns']}")
    lines.append(f"  result: {text_of(item['body'])}")
    return "\n".join(lines) + "\n"


def document_text(rules):
    return "".join(rule_text(item) for item in rules)


def composition_text(name, root, inputs):
    return f"{name}:\n  root: {root}\n  inputs: [{', '.join(inputs)}]\n"


def checked(kind, value):
    if kind == "integer" and value.denominator != 1:
        raise Failed("not an integer")
    return value


def reached_of(rules, root, facts):
    """The rules that the root reaches, in their drawn order; a name that is a fact is never a rule."""
    by_name = {item["name"]: item for item in rules}
    reached, waiting = set(), [root]
    while waiting:
        name = waiting.pop()
        if name in reached or name in facts:
            continue
        reached.add(name)
        waiting += [input_name for input_name, _ in by_name[name]["inputs"]]
    return [item for item in rules if item["name"] in reached]


def run_graph(rules, root, facts):
    """The oracle: each rule that the root reaches, in drawn order, once, on the facts and the results it names;
    the root's value, or Failed. The drawn order puts each rule after the rules it reads."""
    # A fact is read from its decimal text, as a build reads its JSON, never through the binary value of a float.
    values = {name: Fraction(str(value)) for name, value in facts.items()}
    for item in reached_of(rules, root, facts):
        scope = {name: values[name] for name, _ in item["inputs"]}
        for name, kind in item["inputs"]:
            checked(kind, scope[name])
        if item["guard"] is not None and not scope[item["guard"][0]] > item["guard"][1]:
            raise Failed("guard")
        value = value_of(item["body"], scope)
        values[item["name"]] = checked(item["returns"], value) if item["returns"] else value
    return values[root]


def answer_of(rules, root, facts):
    """The expected answer of a line: canonical JSON of the root's number, or invalid at evaluate."""
    try:
        value = run_graph(rules, root, facts)
    except Failed:
        return {"invalid": "evaluate"}
    text = str(value.numerator) if value.denominator == 1 else f"{value.numerator}/{value.denominator}"
    return {"expected": {"$number": text}}
