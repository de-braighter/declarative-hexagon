"""The evidence of a record and its two files, as ARCHIVE.md §2 states them, by the generator's own encoder."""
import hashlib
from decimal import Decimal
from fractions import Fraction

from exact_text import exact_text

FORMAT = "hexagon-decision/1"
NUMBER = "$number"
EVIDENCE_MEMBERS = ("release", "documents", "selector", "facts", "result", "inputs", "allow", "store")


def hash_of(text):
    return hashlib.sha256(text.encode("utf-8", "surrogatepass")).hexdigest()


def exact_of(value):
    """A value of a line as the exact value a read answers: every number a rational, `$number` included (A3)."""
    if isinstance(value, bool) or value is None or isinstance(value, str):
        return value
    if isinstance(value, (int, Decimal, float)):
        return Fraction(Decimal(str(value)))
    if isinstance(value, list):
        return [exact_of(item) for item in value]
    if set(value) == {NUMBER} and isinstance(value[NUMBER], str):
        return Fraction(value[NUMBER])
    return {name: exact_of(item) for name, item in value.items()}


def answer_of(value):
    """An exact value as an answer writes it: a rational as `{"$number": "n/d"}`."""
    if isinstance(value, Fraction):
        text = str(value.numerator) if value.denominator == 1 else f"{value.numerator}/{value.denominator}"
        return {NUMBER: text}
    if isinstance(value, list):
        return [answer_of(item) for item in value]
    if isinstance(value, dict):
        return {name: answer_of(item) for name, item in value.items()}
    return value


def entry_of(evidence, documents_id):
    entry = {"format": FORMAT, **{name: exact_of(evidence.get(name)) for name in EVIDENCE_MEMBERS}}
    entry["documents"] = documents_id
    return entry


def files_of(evidence):
    """The release file's text, the decision file's text and the identifier of a record of the evidence."""
    release = exact_text(exact_of(evidence["documents"]))
    decision = exact_text(entry_of(evidence, hash_of(release)))
    return release, decision, hash_of(decision)


def archive_of(evidence):
    """The files of an archive that holds one record of the evidence, by path."""
    release, decision, identifier = files_of(evidence)
    return {f"releases/{hash_of(release)}": release, f"decisions/{identifier}": decision}


def read_answer(evidence):
    """What a read of a record of the evidence answers (A3)."""
    return {name: answer_of(exact_of(evidence.get(name))) for name in EVIDENCE_MEMBERS}
