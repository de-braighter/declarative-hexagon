"""Java's readings of numbers as JSONLOGIC.md §3.1 and J3 state them, for the generator's own judgement.

Written from JSONLOGIC.md, not from either build: `Double.toString` gives the shortest digits that read back,
and of one digit or two the closest when the shortest is one digit; the boundary compares exact decimals.
"""
from decimal import Decimal, getcontext
from fractions import Fraction

getcontext().prec = 2000
MAX_SAFE = 2 ** 53 - 1
INT_LIMIT = 2 ** 31
PLAIN_LOWEST = Fraction(1, 1000)
PLAIN_LIMIT = 10 ** 7


def digits_of(value):
    """The digits and the exponent of `d.ddd × 10^e` that Java writes for a positive finite double."""
    mantissa, exponent = f"{value:.17e}".split("e")
    for places in range(17):
        text = f"{value:.{places}e}"
        if float(text) == value:
            mantissa, exponent = text.split("e")
            break
    digits = mantissa.replace(".", "")
    if len(digits) == 1:
        two = f"{value:.1e}"
        if float(two) == value and two.split("e")[0].replace(".", "") != digits + "0":
            mantissa, exponent = two.split("e")
            digits = mantissa.replace(".", "")
    return digits, int(exponent)


def java_text(value):
    """Java's `Double.toString`."""
    if value != value:
        return "NaN"
    if value in (float("inf"), float("-inf")):
        return "Infinity" if value > 0 else "-Infinity"
    if value == 0:
        return "-0.0" if str(value).startswith("-") else "0.0"
    sign = "-" if value < 0 else ""
    digits, exponent = digits_of(abs(value))
    if PLAIN_LOWEST <= Fraction(abs(value)) < PLAIN_LIMIT:
        if exponent < 0:
            return f"{sign}0.{'0' * (-exponent - 1)}{digits}"
        whole = digits[: exponent + 1].ljust(exponent + 1, "0")
        return f"{sign}{whole}.{digits[exponent + 1:] or '0'}"
    return f"{sign}{digits[0]}.{digits[1:] or '0'}E{exponent}"


def java_fraction(value):
    """The exact value of the decimal that Java writes for a finite double."""
    return Fraction(Decimal(java_text(value)))


def is_safe(exact, value):
    """Whether an exact decimal crosses the boundary as the double `value`: J3 and §3.1."""
    if value in (float("inf"), float("-inf")):
        return False
    if java_fraction(value) != abs(exact) and java_fraction(value) != exact:
        return False
    return not (exact.denominator == 1 and abs(exact) > MAX_SAFE)


def literal_parts(text):
    """The whole digits, fraction digits and exponent of a JSON number's text, its sign aside."""
    body = text.lstrip("-")
    mantissa, _, exponent = body.replace("E", "e").partition("e")
    whole, _, fraction = mantissa.partition(".")
    return whole, fraction, int(exponent or "0")


def is_safe_literal(text):
    """§3.1 Numbers: the scale must fit an int, and the decimal must cross the boundary."""
    whole, fraction, exponent = literal_parts(text)
    scale = len(fraction) - exponent
    if not -INT_LIMIT <= scale < INT_LIMIT:
        return False
    digits = (whole + fraction).lstrip("0")
    if not digits:
        return True
    if exponent > 400 or exponent < -800:
        return False
    exact = Fraction(int(whole + fraction)) * Fraction(10) ** (exponent - len(fraction))
    return is_safe(exact, nearest_double(exact))


def nearest_double(exact):
    """The double nearest an exact value, infinite past the largest."""
    try:
        return float(exact)
    except OverflowError:
        return float("inf") if exact > 0 else float("-inf")


def fact_double(exact):
    """The double of an exact fact, or None where J3 refuses it."""
    denominator = exact.denominator
    for factor in (2, 5):
        while denominator % factor == 0:
            denominator //= factor
    if denominator != 1:
        return None
    value = nearest_double(exact)
    return value if is_safe(exact, value) else None


def java_double_of(text):
    """Java's `Double.parseDouble` as Q7 states it, or None where it refuses the text."""
    import re
    trimmed = text.strip("".join(chr(code) for code in range(0x21)))
    pattern = (r"[+-]?(NaN|Infinity|0[xX]([0-9a-fA-F]+\.?|[0-9a-fA-F]*\.[0-9a-fA-F]+)[pP][+-]?[0-9]+[fFdD]?"
               r"|([0-9]+\.?[0-9]*|\.[0-9]+)([eE][+-]?[0-9]+)?[fFdD]?)")
    if not re.fullmatch(pattern, trimmed):
        return None
    if "x" in trimmed.lower() and "p" in trimmed.lower():
        return float.fromhex(trimmed.rstrip("fFdD"))
    body = trimmed.rstrip("fFdD")
    return float(body.replace("Infinity", "inf").replace("NaN", "nan"))
