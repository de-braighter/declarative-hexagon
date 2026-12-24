"""The rehashed group of ARCHIVE.md §5: decision and release files that the generator writes by its own encoder,
each named by its SHA-256, so only the canonical read and the checks of A4 can refuse them (A4)."""
import base64
from fractions import Fraction

from archive_evidence import answer_of, entry_of, exact_of, hash_of, read_answer
from exact_text import (FALSE, LIST, NULL, RATIONAL, RECORD, TEXT, TRUE, VERSION, count_bytes, exact_text, raw_text,
                        text_bytes, units_of, value_bytes)

EACH = 5
#: One digit past the bound of BOUNDS.md W1, which the exact read applies to every number it reads.
DIGITS = 10_001
WIDEST = 10_000
DEEP = 1_000


def record_bytes(members):
    """A record of members in the order given, so a test may write them out of order or twice."""
    body = b"".join(text_bytes(name) + data for name, data in members)
    return bytes([RECORD]) + count_bytes(len(members)) + body


def sorted_members(entry):
    return sorted(((name, value_bytes(value)) for name, value in entry.items()), key=lambda m: units_of(m[0]))


def entry_text(members, version=VERSION, tail=b""):
    return raw_text(bytes([version]) + record_bytes(members) + tail)


def with_member(entry, name, data):
    members = [(each, value) for each, value in sorted_members(entry) if each != name]
    return sorted(members + [(name, data)], key=lambda m: units_of(m[0]))


def rational_bytes(numerator, denominator):
    return bytes([RATIONAL]) + text_bytes(numerator) + text_bytes(denominator)


def deep_list(depth):
    data = bytes([LIST]) + count_bytes(0)
    for _ in range(depth):
        data = bytes([LIST]) + count_bytes(1) + data
    return data


def deep_record(depth):
    data = record_bytes([])
    for _ in range(depth):
        data = record_bytes([("r", data)])
    return data


def padded_entry(entry, padding):
    """The entry with a note whose length gives its Base64 text the padding asked for, so a test can drop it."""
    for length in range(3):
        text = exact_text({**entry, "note": "n" * length})
        if text.endswith("=" * padding) and not text.endswith("=" * (padding + 1)):
            return text
    raise SystemExit("no note gives the padding")


def unpadded(entry):
    return padded_entry(entry, 1).rstrip("=")


def url_alphabet(entry):
    """A text that holds `+` or `/`, written with the URL alphabet's `-` and `_` and nothing else changed."""
    for length in range(64):
        text = exact_text({**entry, "note": "\u00fb" * length})
        if "+" in text or "/" in text:
            return text.replace("+", "-").replace("/", "_")
    raise SystemExit("no note gives a + or a /")


def canonical_refusals(entry):
    """Texts that no value reads to canonically, each by its label (§2)."""
    members = sorted_members(entry)
    plain = entry_text(members)
    facts = lambda data: entry_text(with_member(entry, "facts", data))
    fact = lambda data: facts(record_bytes([("f", data)]))
    return [
        ("Base64 without its padding", unpadded(entry)),
        ("Base64 of the URL alphabet", url_alphabet(entry)),
        ("Base64 with a line break", plain[:8] + "\n" + plain[8:]),
        ("a version byte of 2", entry_text(members, version=2)),
        ("an unknown tag", fact(bytes([7]))),
        ("a trailing byte", entry_text(members, tail=b"\x00")),
        ("a negative count", fact(bytes([LIST]) + count_bytes(-1))),
        ("a count above the bytes left", fact(bytes([LIST]) + count_bytes(1 << 20))),
        ("a duplicate member", facts(record_bytes([("f", bytes([TRUE])), ("f", bytes([TRUE]))]))),
        ("members out of order", facts(record_bytes([("b", bytes([TRUE])), ("a", bytes([TRUE]))]))),
        ("members in code point order, not UTF-16 order",
         facts(record_bytes([("\uffff", bytes([NULL])), ("\U0001f600", bytes([NULL]))]))),
        ("a rational not in lowest terms", fact(rational_bytes("2", "4"))),
        ("a rational with a sign +", fact(rational_bytes("+1", "3"))),
        ("a rational with a leading zero", fact(rational_bytes("01", "3"))),
        ("a rational of -0", fact(rational_bytes("-0", "1"))),
        ("a negative denominator", fact(rational_bytes("1", "-3"))),
        ("a zero denominator", fact(rational_bytes("1", "0"))),
        ("a numerator of 10,001 digits", fact(rational_bytes("1" * DIGITS, "1"))),
        ("a denominator of 10,001 digits", fact(rational_bytes("1", "1" * DIGITS))),
        # The entry and `facts` hold the fact, so a list of depth DEEP - 2 lies inside DEEP others.
        ("a list inside 1,000 others", fact(deep_list(DEEP - 2))),
        ("a record inside 1,000 others", fact(deep_record(DEEP - 2))),
    ]


def member_refusals(entry):
    """Canonical texts whose entry A4 refuses, by their label."""
    member = lambda name, value: exact_text({**entry, name: value})
    return [
        ("an entry that is a list", exact_text([entry["format"]])),
        ("another format", member("format", "hexagon-decision/2")),
        ("no format", exact_text({name: value for name, value in entry.items() if name != "format"})),
        ("documents that are no text", member("documents", Fraction(1))),
        ("documents in upper case", member("documents", entry["documents"].upper())),
        ("a release that is no text", member("release", None)),
        ("a selector that is no text", member("selector", True)),
        ("facts that are a list", member("facts", [])),
        ("inputs that hold a number", member("inputs", {"x": Fraction(1)})),
        ("a store that is a text", member("store", "allowed")),
        ("an allow that is a Boolean", member("allow", True)),
    ]


def controls(entry, evidence):
    """Canonical texts that read, with the answer the generator states (A3, A4)."""
    answer = read_answer(evidence)
    extra = exact_text({**entry, "note": "an extra member"})
    without = exact_text({name: value for name, value in entry.items() if name not in ("result", "allow")})
    any_result = exact_text({**entry, "result": [Fraction(1, 3), {"x": None}]})
    deepest = [[]]
    for _ in range(DEEP - 4):
        deepest = [deepest]
    # The entry and `facts` hold the list of `f`, so its innermost list lies inside 997 lists and 999 others.
    edge = {**entry, "facts": {"f": deepest}}
    widest = {**entry, "facts": {"f": Fraction(int("9" * WIDEST))}}
    narrow = {**entry, "facts": {"f": Fraction(1, int("9" * WIDEST))}}
    return [
        ("a list inside 999 others", exact_text(edge), {**answer, "facts": answer_of(edge["facts"])}),
        ("a numerator of 10,000 digits", exact_text(widest), {**answer, "facts": answer_of(widest["facts"])}),
        ("a denominator of 10,000 digits", exact_text(narrow), {**answer, "facts": answer_of(narrow["facts"])}),
        ("an extra member", extra, answer),
        ("no result and no allow", without, {**answer, "result": None, "allow": None}),
        ("a result of a list", any_result, {**answer, "result": answer_of([Fraction(1, 3), {"x": None}])}),
    ]


def release_refusals(evidence):
    """Release files that A4 refuses, each with the decision file that names it."""
    documents = exact_of(evidence["documents"])
    return [
        ("a release file of a list", exact_text(list(documents.values()))),
        ("a release file that holds a number", exact_text({**documents, "rules": Fraction(1)})),
        ("a release file in another version", raw_text(b"\x02" + base64.b64decode(exact_text(documents))[1:])),
        ("a release file with a trailing byte", raw_text(base64.b64decode(exact_text(documents)) + b"\x00")),
        ("a release file with members out of order",
         raw_text(bytes([VERSION]) + record_bytes(sorted_members(documents)[::-1]))),
        ("a release file that is no Base64", "not Base64!"),
    ]
