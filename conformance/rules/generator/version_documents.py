"""The oracle's canonical JSON and fingerprints, and the YAML presentations of a drawn library (VERSIONS.md §3, §4).

A document is drawn as data: a dict of rules, each a dict whose values are texts, lists of texts or dicts. This file
writes that data as YAML text in several presentations, and computes fingerprints from the data alone."""
import hashlib
import json
import pathlib
import re

SHORT_ESCAPES = {0x22: '\\"', 0x5C: "\\\\", 0x08: "\\b", 0x0C: "\\f", 0x0A: "\\n", 0x0D: "\\r", 0x09: "\\t"}
EXAMPLE = pathlib.Path(__file__).resolve().parents[3] / "example" / "versioned-renewal"
PLAIN = re.compile(r"[A-Za-z_][A-Za-z0-9_ <>=+\-*/().']*[A-Za-z0-9_)']\Z|[A-Za-z_]\Z")
MAX_ALIASES = 50
RESERVED_WORDS = {"true", "false", "null", "yes", "no", "on", "off", "y", "n"}


def code_units(text):
    encoded = text.encode("utf-16-be", "surrogatepass")
    return [int.from_bytes(encoded[index:index + 2], "big") for index in range(0, len(encoded), 2)]


def quoted(text):
    parts = []
    for unit in code_units(text):
        if unit in SHORT_ESCAPES:
            parts.append(SHORT_ESCAPES[unit])
        elif unit < 0x20 or unit > 0x7E:
            parts.append("\\u%04x" % unit)
        else:
            parts.append(chr(unit))
    return '"' + "".join(parts) + '"'


def canonical(data):
    if isinstance(data, str):
        return quoted(data)
    if isinstance(data, dict):
        # Python orders texts by their code points, as Java's KEY_ORDER does.
        return "{" + ",".join(quoted(name) + ":" + canonical(data[name]) for name in sorted(data)) + "}"
    return "[" + ",".join(canonical(item) for item in data) + "]"


def fingerprint(data):
    return hashlib.sha256(canonical(data).encode("utf-8")).hexdigest()


def release(rules, pins, schemas):
    return fingerprint({"rules": rules, "pins": pins, "schemas": schemas})


def check_example():
    """The oracle's canonical JSON must give the three pins that the example holds before any line is written."""
    pins = json.loads((EXAMPLE / "pins.json").read_text(encoding="utf-8"))
    terms = {"months": "integer", "pause": "integer"}
    results = {"V1": "months <= 60", "V2": "months <= 48", "V3": "months + pause <= 48"}
    for name, result in results.items():
        rule = {"inputs": terms, "guard": "months > 0 and pause >= 0", "returns": "boolean", "result": result}
        if fingerprint(rule) != pins[name]:
            raise SystemExit(f"the oracle does not give the example's pin of {name}")


def is_plain(text):
    return bool(PLAIN.match(text)) and text.lower() not in RESERVED_WORDS and " #" not in text


def double_quoted(text):
    out = []
    for character in text:
        point = ord(character)
        if character in '"\\':
            out.append("\\" + character)
        elif needs_escape(character):
            out.append("\\u%04x" % point)
        else:
            out.append(character)
    return '"' + "".join(out) + '"'


def needs_escape(character):
    point = ord(character)
    return point < 0x20 or point == 0x7F or 0xFFFE <= point <= 0xFFFF or 0xD800 <= point <= 0xDFFF


def single_quoted(text):
    if any(needs_escape(character) for character in text):
        return double_quoted(text)
    return "'" + text.replace("'", "''") + "'"


def scalar(text, style, flow):
    if style == "plain" and is_plain(text) and not (flow and re.search(r"[,\[\]{}]", text)):
        return text
    return single_quoted(text) if style == "single" else double_quoted(text)


def flow(data, style):
    if isinstance(data, str):
        return scalar(data, style, True)
    if isinstance(data, dict):
        return "{" + ", ".join(f"{scalar(key, style, True)}: {flow(value, style)}" for key, value in data.items()) + "}"
    return "[" + ", ".join(flow(item, style) for item in data) + "]"


class Presentation:
    """How one variant writes a document: the order of members, the style of scalars and collections, and its trims."""

    def __init__(self, chance, style="plain", flow_depth=99, indent=2, comments=False, anchors=False, shuffle=False):
        self.chance, self.style, self.flow_depth, self.indent = chance, style, flow_depth, indent
        self.comments, self.anchors, self.shuffle = comments, anchors, shuffle
        self.anchored = {}
        self.repeats = {}

    def ordered(self, data, depth):
        """The members in the drawn order; the inputs of a rule keep theirs, since a run binds facts in that order."""
        items = list(data.items())
        if self.shuffle and depth <= 1:
            self.chance.shuffle(items)
        return items

    def value(self, data, depth):
        """The text after `key:`: an alias, a scalar or a flow collection inline, or a block on the next lines."""
        if isinstance(data, str):
            return " " + scalar(data, self.style, False)
        anchor = self.anchor_of(data)
        if anchor.startswith("*"):
            return " " + anchor
        if depth >= self.flow_depth or not data:
            return f" {anchor}{flow(data if not isinstance(data, dict) else dict(self.ordered(data, depth + 1)), self.style)}".rstrip()
        return (" " + anchor).rstrip() + "\n" + self.block(data, depth + 1).rstrip("\n")

    def anchor_of(self, data):
        """An anchor for a mapping that the document holds twice or more, and an alias where it comes again."""
        if not self.anchors or not isinstance(data, dict) or self.repeats.get(canonical(data), 0) < 2:
            return ""
        key = canonical(data)
        if key in self.anchored:
            return "*" + self.anchored[key]
        self.anchored[key] = f"a{len(self.anchored)}"
        return f"&{self.anchored[key]} "

    def block(self, data, depth):
        pad = " " * (self.indent * depth)
        if isinstance(data, list):
            return "".join(f"{pad}- {flow(item, self.style) if not isinstance(item, str) else scalar(item, self.style, False)}\n"
                           for item in data)
        lines = []
        for key, item in self.ordered(data, depth):
            if self.comments and depth == 0:
                lines.append(f"{pad}# the rule {key}\n\n")
            lines.append(f"{pad}{scalar(key, self.style, False)}:{self.value(item, depth)}\n")
        return "".join(lines)

    def count(self, data):
        if isinstance(data, dict):
            self.repeats[canonical(data)] = self.repeats.get(canonical(data), 0) + 1
            for item in data.values():
                self.count(item)

    def document(self, data):
        self.anchored, self.repeats = {}, {}
        for rule in data.values():
            self.count(rule)
        text = self.block(data, 0)
        if text.count("*") > MAX_ALIASES:
            raise SystemExit("a presentation would pass the 50 aliases of the subset")
        return text


def presentations(chance):
    """Four ways to write one document, each reading to the same data (V1)."""
    return [Presentation(chance),
            Presentation(chance, style="double", indent=4, comments=True, shuffle=True),
            Presentation(chance, flow_depth=1, shuffle=True),
            Presentation(chance, style="single", anchors=True, comments=True, shuffle=True)]


def pins_text(pins, chance, spread=False):
    items = list(pins.items())
    chance.shuffle(items)
    if spread:
        return "{\n" + ",\n".join(f"  {json.dumps(name)}: {json.dumps(pin)}" for name, pin in items) + "\n}\n"
    return json.dumps(dict(items)) + "\n"
