"""One generated case: a rule document, its facts as JSON text, and the answer of the oracle."""
import json

from rules import document_of, run

FACTS = "@facts@"


def case(law, label, rule, facts="{}", compile_invalid=False, document=None, answer=None):
    """A case whose answer the oracle computes, `invalid` at `compile` for a document refused on purpose,
    or the expected value of a hand-written document that the oracle cannot read."""
    if answer is not None:
        answer = {"expected": answer}
    else:
        answer = {"invalid": "compile"} if compile_invalid else run(rule, facts)
    row = {"law": law, "label": label, "document": document or document_of(rule), "rule": "r", "facts": facts}
    row.update(answer)
    return row


def line_of(row):
    """The JSON line, with the facts spliced in as their text so every number keeps its form."""
    facts = row["facts"]
    text = json.dumps({**row, "facts": FACTS}, ensure_ascii=True)
    return text.replace(json.dumps(FACTS), facts, 1)


def facts_text(pairs):
    """Facts as JSON text from pairs of a name and the JSON text of its value."""
    return "{" + ", ".join(f"{json.dumps(name)}: {value}" for name, value in pairs) + "}"
