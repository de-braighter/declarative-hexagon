"""ExactValues' text as ARCHIVE.md §2 states it, written from that paragraph alone: an encoder for the generator.

A value is None, a bool, a Fraction, a str (which may hold lone surrogates), a list, or a dict of str keys."""
import base64
import struct
from fractions import Fraction

VERSION = 1
NULL, FALSE, TRUE, RATIONAL, TEXT, LIST, RECORD = range(7)


def units_of(text):
    """The UTF-16 code units of a text, big-endian, lone surrogates kept."""
    return text.encode("utf-16-be", "surrogatepass")


def count_bytes(count):
    return struct.pack(">i", count)


def text_bytes(text):
    units = units_of(text)
    return count_bytes(len(units) // 2) + units


def value_bytes(value):
    if value is None:
        return bytes([NULL])
    if value is True or value is False:
        return bytes([TRUE if value else FALSE])
    if isinstance(value, Fraction):
        return bytes([RATIONAL]) + text_bytes(str(value.numerator)) + text_bytes(str(value.denominator))
    if isinstance(value, str):
        return bytes([TEXT]) + text_bytes(value)
    if isinstance(value, list):
        return bytes([LIST]) + count_bytes(len(value)) + b"".join(value_bytes(item) for item in value)
    members = sorted(value.items(), key=lambda member: units_of(member[0]))
    body = b"".join(text_bytes(name) + value_bytes(item) for name, item in members)
    return bytes([RECORD]) + count_bytes(len(members)) + body


def raw_text(data):
    """Standard Base64 with padding of the bytes."""
    return base64.b64encode(data).decode("ascii")


def exact_text(value):
    return raw_text(bytes([VERSION]) + value_bytes(value))
