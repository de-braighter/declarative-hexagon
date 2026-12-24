"""The generator's own judgement of JSONLOGIC.md §3.1: whether Java's provider loads a document.

Written from §3.1 alone: strict JSON, at most 255 levels, one operator per object with a count it takes, and
every number safe. It answers True when the document loads, and False when it is `invalid` at `compile`.
"""
import re

from jsonlogic_java import is_safe_literal

MAX_NESTING = 255
OPERATORS = ["var", "+", "-", "*", "/", "%", "min", "max", ">", ">=", "<", "<=", "if", "?:", "==", "!=", "===",
             "!==", "!", "!!", "and", "or", "map", "filter", "reduce", "all", "some", "none", "merge", "in", "cat",
             "substr", "missing", "missing_some"]
WHITE = " \t\n\r"
NUMBER = re.compile(r"-?(0|[1-9][0-9]*)(\.[0-9]+)?([eE][+-]?[0-9]+)?")
ESCAPES = {'"': '"', "\\": "\\", "/": "/", "b": "\b", "f": "\f", "n": "\n", "r": "\r", "t": "\t"}
LITERAL_SIGNS = set(" \t\n\r\f,:]}[{/\\;#=")


class Refused(Exception):
    pass


def takes(operator, count):
    if operator in ("==", "!=", "===", "!==", "map", "filter", "all", "some", "none"):
        return count == 2
    if operator == "substr":
        return count in (2, 3)
    if operator == "reduce":
        return count == 3
    if operator in ("and", "or"):
        return count >= 1
    if operator == "missing_some":
        return count >= 2
    if operator == "var":
        return count <= 2
    return True


class Text:
    def __init__(self, text):
        self.text = text
        self.at = 0

    def peek(self):
        while self.at < len(self.text) and self.text[self.at] in WHITE:
            self.at += 1
        return self.text[self.at] if self.at < len(self.text) else ""

    def take(self, sign):
        if self.peek() != sign:
            raise Refused(sign)
        self.at += 1


def value(text, depth):
    sign = text.peek()
    if sign == "{":
        return operation(text, depth + 1)
    if sign == "[":
        return array(text, depth + 1)
    if sign == '"':
        return string(text)
    return scalar(text)


def array(text, depth):
    if depth > MAX_NESTING:
        raise Refused("nesting")
    text.take("[")
    items = []
    if text.peek() == "]":
        text.take("]")
        return ("array", items)
    while True:
        items.append(value(text, depth))
        if text.peek() == ",":
            text.take(",")
            continue
        text.take("]")
        return ("array", items)


def operation(text, depth):
    if depth > MAX_NESTING:
        raise Refused("nesting")
    text.take("{")
    if text.peek() != '"':
        raise Refused("no operator")
    name = string(text)
    if name not in OPERATORS:
        raise Refused("operator")
    text.take(":")
    argument = value(text, depth)
    count = len(argument[1]) if isinstance(argument, tuple) and argument[0] == "array" else 1
    if not takes(name, count):
        raise Refused("count")
    text.take("}")
    return ("operation", name)


def string(text):
    text.take('"')
    out = []
    while True:
        if text.at >= len(text.text):
            raise Refused("open text")
        sign = text.text[text.at]
        text.at += 1
        if sign == '"':
            return "".join(out)
        if sign != "\\":
            out.append(sign)
            continue
        escape = text.text[text.at:text.at + 1]
        text.at += 1
        if escape == "u":
            hex_digits = text.text[text.at:text.at + 4]
            if not re.fullmatch(r"[0-9a-fA-F]{4}", hex_digits):
                raise Refused("escape")
            out.append(chr(int(hex_digits, 16)))
            text.at += 4
        elif escape in ESCAPES:
            out.append(ESCAPES[escape])
        else:
            raise Refused("escape")


def ends_literal(text, end):
    return end >= len(text.text) or text.text[end] in LITERAL_SIGNS


def scalar(text):
    for word in ("true", "false", "null"):
        if text.text.startswith(word, text.at) and ends_literal(text, text.at + len(word)):
            text.at += len(word)
            return word
    match = NUMBER.match(text.text, text.at)
    if match is None or match.end() == text.at or not ends_literal(text, match.end()):
        raise Refused("literal")
    if not is_safe_literal(match.group(0)):
        raise Refused("number")
    text.at = match.end()
    return match.group(0)


def loads(document):
    """Whether Java's provider loads the document by §3.1."""
    text = Text(document)
    try:
        value(text, 0)
        return text.peek() == ""
    except (Refused, RecursionError):
        return False
