"""The documents and rows of bounds.jsonl, in the form of generated.jsonl."""
import json

from bounds_tree import MAX_DEPTH, depth_of, text_of
from bounds_value import value_of
from exact import Invalid, canonical, fact_of


def scalar(text):
    """An expression as a double-quoted YAML scalar on one line."""
    return json.dumps(text, ensure_ascii=True)


def document(result=None, inputs=(), guard=None, derive=(), templates=(), fold=None):
    """A rule `r`: inputs as pairs of a name and a type, texts already written, a fold as pairs of parts."""
    lines = ["r:", "  inputs: {}" if not inputs else "  inputs:"]
    lines += [f"    {label}: {kind}" for label, kind in inputs]
    if templates:
        lines.append("  templates:")
        lines += [f"    {label}: {scalar(body)}" for label, body in templates]
    if guard is not None:
        lines.append(f"  guard: {scalar(guard)}")
    if derive:
        lines.append("  derive:")
        lines += [f"    - {label}: {part}" for label, part in derive]
    if fold is not None:
        lines += [f"  {label}: {part}" for label, part in fold]
    elif isinstance(result, dict):
        lines.append("  result:")
        lines += [f"    {label}: {scalar(text)}" for label, text in result.items()]
    else:
        lines.append(f"  result: {scalar(result)}")
    return "\n".join(lines) + "\n"


def row(law, label, text, facts="{}", expected=None, invalid=None, pad=None):
    """A row with an expected value, or invalid at a stage."""
    answer = {"invalid": invalid} if invalid is not None else {"expected": canonical(expected)}
    line = {"law": law, "label": label, "document": text, "rule": "r", "facts": facts, **answer}
    if pad is not None:
        line["pad"] = {"text": pad[0], "times": pad[1]}
    return line


def answer_of(tree, bindings):
    """The oracle's answer to a tree as a whole result: invalid at compile past the depth, else its value."""
    if depth_of(tree) > MAX_DEPTH:
        return {"invalid": "compile"}
    try:
        return {"expected": value_of(tree, bindings)}
    except Invalid as refusal:
        return {"invalid": refusal.stage}


def tree_row(law, label, tree, facts=(), templates=()):
    """A rule whose result is the tree, over number facts given as pairs of a name and their JSON text."""
    bindings = {label_: fact_of(text) for label_, text in facts}
    answer = answer_of(tree, bindings)
    facts_text = "{" + ", ".join(f"{json.dumps(label_)}: {text}" for label_, text in facts) + "}"
    text = document(text_of(tree), inputs=[(label_, "number") for label_, _ in facts], templates=templates)
    return row(law, label, text, facts_text, answer.get("expected"), answer.get("invalid"))


def nest(times, wrap, inner):
    """`inner` wrapped `times` times, without recursion, so a deep tree stays cheap to build."""
    tree = inner
    for _ in range(times):
        tree = wrap(tree)
    return tree
