"""One line of jsonlogic.jsonl, with its facts spliced in as JSON text so every number keeps its form."""
import json
from fractions import Fraction

FACTS = "@facts@"


def number(value):
    """A value in the canonical form of LAWS.md §1."""
    exact = Fraction(value)
    text = str(exact.numerator) if exact.denominator == 1 else f"{exact.numerator}/{exact.denominator}"
    return {"$number": text}


def facts_text(pairs):
    """Facts as JSON text from pairs of a name and the JSON text of its value."""
    return "{" + ", ".join(f"{json.dumps(name, ensure_ascii=True)}: {value}" for name, value in pairs) + "}"


def text_fact(value):
    return json.dumps(value, ensure_ascii=True)


def line(law, label, document, inputs=None, returns="string", facts=(), oracle="java", **answer):
    """A line; `answer` is `kind=` of the generator, `expected=` or `invalid=` of a decision, or nothing."""
    row = {"law": law, "label": label, "oracle": oracle, "document": document, "inputs": inputs or {},
           "returns": returns, "facts": facts_text(facts)}
    row.update(answer)
    return row


def generator_line(law, label, document, answer_class, **fields):
    """A line whose answer's class the generator states: `compile` or `evaluate` for a refusal, `value`."""
    return line(law, label, document, oracle="generator", **{"class": answer_class}, **fields)


def decision_line(law, label, document, answer, **fields):
    """A line whose answer a statement of the laws gives: a value, or the stage of a refusal."""
    if isinstance(answer, Refusal):
        return line(law, label, document, oracle="decision", invalid=answer.stage, **fields)
    return line(law, label, document, oracle="decision", expected=canonical(answer), **fields)


class Refusal:
    def __init__(self, stage):
        self.stage = stage


EVALUATE = Refusal("evaluate")
COMPILE = Refusal("compile")


def canonical(value):
    if isinstance(value, bool) or value is None or isinstance(value, str):
        return value
    return number(value)


def text_of(row, index):
    """The JSON line."""
    facts = row["facts"]
    text = json.dumps({"id": f"j{index:04d}", **{**row, "facts": FACTS}}, ensure_ascii=True)
    return text.replace(json.dumps(FACTS), facts, 1)
