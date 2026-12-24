"""A rule of one name, its YAML document, and its answer by the oracle: inputs, guard, derivations, body."""
import json
from dataclasses import dataclass, field
from fractions import Fraction

from exact import MAX_REPETITIONS, Invalid, canonical, code_units, fact_of, integer_in, refuse
from trees import text_of, value_of


@dataclass
class Rule:
    inputs: list  # pairs of a name and a contract: "number", "integer", "boolean", "string" or a list of labels
    result: object = None  # a tree, or a dict of trees for a record
    guard: object = None
    derive: list = field(default_factory=list)  # pairs of a name and a tree
    fold: object = None  # a dict with "source", "seed", "step" and optional "finish"
    returns: object = None
    full: bool = False  # print every operation in parentheses


def scalar(tree, full):
    # Every character beyond ASCII is escaped, so that YAML 1.1 and 1.2 read one text.
    return json.dumps(text_of(tree, full), ensure_ascii=True)


def body_lines(key, body, full, indent):
    if isinstance(body, dict):
        return [f"{indent}{key}:"] + [f"{indent}  {name}: {scalar(tree, full)}" for name, tree in body.items()]
    return [f"{indent}{key}: {scalar(body, full)}"]


def contract_text(contract):
    return "[" + ", ".join(contract) + "]" if isinstance(contract, list) else contract


def document_of(rule):
    """The rule document as YAML, every expression a double-quoted scalar."""
    lines = ["r:", "  inputs: {}" if not rule.inputs else "  inputs:"]
    lines += [f"    {name}: {contract_text(contract)}" for name, contract in rule.inputs]
    if rule.returns is not None:
        lines.append(f"  returns: {rule.returns}")
    if rule.guard is not None:
        lines.append(f"  guard: {scalar(rule.guard, rule.full)}")
    if rule.derive:
        lines.append("  derive:")
        lines += [f"    - {name}: {scalar(tree, rule.full)}" for name, tree in rule.derive]
    if rule.fold is None:
        lines += body_lines("result", rule.result, rule.full, "  ")
    else:
        lines.append(f"  fold: {scalar(rule.fold['source'], rule.full)}")
        for key in ("seed", "step", "finish"):
            if key in rule.fold:
                lines += body_lines(key, rule.fold[key], rule.full, "  ")
    return "\n".join(lines) + "\n"


def fact_value(raw):
    if isinstance(raw, str) and raw.startswith("\0"):
        return fact_of(raw[1:])
    if isinstance(raw, str):
        return code_units(raw)
    if isinstance(raw, dict):
        return {name: fact_value(item) for name, item in raw.items()}
    return [fact_value(item) for item in raw] if isinstance(raw, list) else raw


def facts_of(text):
    """Facts read from JSON text, every number exact from its source."""
    keep = lambda source: "\0" + source  # noqa: E731
    return json.loads(text, parse_int=keep, parse_float=keep, parse_constant=keep)


def check(contract, value):
    if isinstance(contract, list):
        if not isinstance(value, tuple) or value not in [code_units(label) for label in contract]:
            refuse("expected one of the labels")
        return
    kinds = {"number": Fraction, "integer": Fraction, "boolean": bool, "string": tuple}
    if not isinstance(value, kinds[contract]) or (contract == "integer" and value.denominator != 1):
        refuse("expected " + contract)


def bindings_of(rule, raw_facts):
    if not isinstance(raw_facts, dict) or sorted(raw_facts) != sorted(name for name, _ in rule.inputs):
        refuse("expected exactly these inputs")
    bindings = {}
    for name, contract in rule.inputs:
        value = fact_value(raw_facts[name])
        check(contract, value)
        bindings[name] = value
    return bindings


def body_value_of(body, bindings):
    if isinstance(body, dict):
        return {name: value_of(tree, bindings) for name, tree in body.items()}
    return value_of(body, bindings)


def fold_of(fold, bindings):
    count = integer_in(body_value_of(fold["source"], bindings), 0, MAX_REPETITIONS, "invalid fold count")
    accumulator = body_value_of(fold["seed"], bindings)
    for _ in range(count):
        accumulator = body_value_of(fold["step"], {**bindings, "acc": accumulator})
    return body_value_of(fold["finish"], {"acc": accumulator}) if "finish" in fold else accumulator


def run(rule, facts_text):
    """The answer of the oracle: a canonical value, or the stage where the rule fails."""
    try:
        bindings = bindings_of(rule, facts_of(facts_text))
        if rule.guard is not None and not body_value_of(rule.guard, bindings):
            refuse("outside domain")
        for name, tree in rule.derive:
            bindings[name] = body_value_of(tree, bindings)
        value = body_value_of(rule.result, bindings) if rule.fold is None else fold_of(rule.fold, bindings)
        if rule.returns is not None:
            check(rule.returns, value)
        return {"expected": canonical(value)}
    except Invalid as refusal:
        return {"invalid": refusal.stage}
