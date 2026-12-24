"""Exact numbers and texts of the oracle: fractions from a strict reader, rounding by integer division.

The oracle follows docs/rules.md and LAWS.md. It shares no code with either build.
"""
import re
from fractions import Fraction

MAX_REPETITIONS = 600
MAX_DECIMAL_PLACES = 18
MAX_DIGITS = 1000
LITERAL = re.compile(r"[0-9]+(\.[0-9]+)?")
FACT = re.compile(r"-?(0|[1-9][0-9]*)(\.[0-9]+)?([eE][+-]?[0-9]+)?")


class Invalid(Exception):
    """A rule that the language refuses; the stage says when."""

    def __init__(self, stage, reason):
        super().__init__(reason)
        self.stage = stage


def refuse(reason):
    raise Invalid("evaluate", reason)


def decimal_of(text, pattern):
    """The exact value of a decimal text that the pattern admits, never through Fraction(text)."""
    if not pattern.fullmatch(text):
        raise ValueError("not a number of this form: " + text)
    mantissa, _, exponent = text.lower().partition("e")
    negative = mantissa.startswith("-")
    whole, _, fraction = mantissa.lstrip("-").partition(".")
    scale = len(fraction) - int(exponent or "0")
    digits = (whole + fraction).lstrip("0") or "0"
    if digits == "0":
        return Fraction(0)  # a zero is exempt from the bound, so its exponent is never expanded (review 2, S7)
    if (scale > MAX_DIGITS or len(digits) - scale > MAX_DIGITS):
        refuse("number beyond 1000 digits")
    units = int(whole + fraction) * (-1 if negative else 1)
    return Fraction(units, 10 ** scale) if scale >= 0 else Fraction(units * 10 ** -scale)


def literal_of(text):
    return decimal_of(text, LITERAL)


def fact_of(text):
    return decimal_of(text, FACT)


def integer_in(value, lowest, highest, reason):
    if not isinstance(value, Fraction) or value.denominator != 1 or not lowest <= value <= highest:
        refuse(reason)
    return int(value)


def power(base, exponent):
    count = integer_in(exponent, -MAX_REPETITIONS, MAX_REPETITIONS, "invalid power")
    if base == 0 and count <= 0:
        refuse("undefined power")
    return base ** count


def divide(left, right):
    if right == 0:
        refuse("division by zero")
    return left / right


def rounding_of(value, places, mode):
    """Rounds to a multiple of 10^-places; a tie goes away from zero (HALF_UP) or to the even unit."""
    scale = 10 ** places
    magnitude = abs(value) * scale
    units, remainder = divmod(magnitude.numerator, magnitude.denominator)
    twice = 2 * remainder
    if twice > magnitude.denominator or (twice == magnitude.denominator and (mode == "HALF_UP" or units % 2 == 1)):
        units += 1
    return Fraction(-units if value < 0 else units, scale)


def code_units(text):
    """A text as the UTF-16 code units that Java and JavaScript hold."""
    units = []
    for character in text:
        point = ord(character)
        if point >= 0x10000:
            point -= 0x10000
            units += [0xD800 + (point >> 10), 0xDC00 + (point & 0x3FF)]
        else:
            units.append(point)
    return tuple(units)


def canonical(value):
    """The value in the canonical JSON form of the shared cases."""
    if isinstance(value, bool) or value is None:
        return value
    if isinstance(value, Fraction):
        text = str(value.numerator) if value.denominator == 1 else f"{value.numerator}/{value.denominator}"
        return {"$number": text}
    if isinstance(value, tuple):
        return "".join(map(chr, value))
    if isinstance(value, dict):
        return {name: canonical(item) for name, item in value.items()}
    return [canonical(item) for item in value]
