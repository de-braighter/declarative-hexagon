"""The cases of W1 in BOUNDS.md: numbers of 10,000 and of 10,001 digits, made by every operation."""
import math

from bounds_row import document, row, tree_row
from bounds_tree import binary, call, conditional, lit, name, paren, unary

LAW = "W1"
THOUSAND = "1E+999"  # 10^999, a fact of exactly 1,000 digits
NINES = "9" * 1000  # 10^1000 - 1, coprime with 10
A, B = name("a"), name("b")


def times(left, right):
    return binary("*", left, right)


def plus(left, right):
    return binary("+", left, right)


def over(left, right):
    return binary("/", left, right)


def ten_to(exponent):
    """10^exponent from the fact a = 10^999 and a literal, as a tree with the fewest digits written."""
    powers, rest = divmod(exponent, 999)
    tree = binary("**", A, lit(str(powers))) if powers else lit("1")
    return times(paren(tree), lit("1" + "0" * rest)) if rest else tree


def crafted():
    """Each operation once at the bound and once past it."""
    facts = [("a", THOUSAND)]
    both = [("a", THOUSAND), ("b", NINES)]
    yield tree_row(LAW, "a product of 10,000 digits", ten_to(9999), facts)
    yield tree_row(LAW, "a product of 10,001 digits", ten_to(10000), facts)
    yield tree_row(LAW, "a denominator of 10,000 digits", over(lit("1"), paren(ten_to(9999))), facts)
    yield tree_row(LAW, "a denominator of 10,001 digits", over(lit("1"), paren(ten_to(10000))), facts)
    yield tree_row(LAW, "a negated number of 10,000 digits", unary("-", paren(ten_to(9999))), facts)
    yield tree_row(LAW, "a signed number of 10,000 digits", unary("+", paren(ten_to(9999))), facts)
    nines = binary("-", times(paren(binary("-", paren(ten_to(9999)), lit("1"))), lit("10")), lit("1"))
    nines = plus(nines, lit("10"))  # 10^10000 - 1: ten thousand nines
    yield tree_row(LAW, "a sum of ten thousand nines", nines, facts)
    yield tree_row(LAW, "a sum that carries to 10,001 digits", plus(paren(nines), lit("1")), facts)
    yield tree_row(LAW, "a difference that carries to 10,001 digits", binary("-", unary("-", paren(nines)), lit("1")), facts)
    yield tree_row(LAW, "a quotient of 10,000 digits over 3", over(paren(ten_to(9999)), lit("3")), facts)
    small = over(binary("**", A, lit("11")), binary("**", A, lit("11")))
    yield tree_row(LAW, "an intermediate beyond the bound whose quotient is 1", small, facts)
    yield tree_row(LAW, "control: the same quotient within the bound", over(binary("**", A, lit("10")), binary("**", A, lit("10"))), facts)
    beyond = binary("**", A, lit("11"))
    yield tree_row(LAW, "a skipped branch beyond the bound gives a value", conditional(lit("1"), name("true"), beyond), facts)
    yield tree_row(LAW, "the same branch taken is invalid", conditional(lit("1"), name("false"), beyond), facts)
    test = binary(">", beyond, lit("0"))
    yield tree_row(LAW, "a skipped operand of and gives a value", binary("and", name("false"), test), facts)
    yield tree_row(LAW, "a skipped operand of or gives a value", binary("or", name("true"), test), facts)
    yield tree_row(LAW, "the same operand of and evaluated is invalid", binary("and", name("true"), test), facts)
    for digits in (10_000, 10_001):
        # 10^(digits - 5000) and (10^1000 - 1)^5, which has 5,000 digits, share no factor.
        sum_tree = plus(over(lit("1"), paren(ten_to(digits - 5000))), over(lit("1"), binary("**", B, lit("5"))))
        yield tree_row(LAW, f"a sum over coprime denominators of {digits} digits in all", sum_tree, both)
    tiny = over(lit("1"), paren(ten_to(9999)))
    yield tree_row(LAW, "a sum whose unreduced denominator passes the bound and whose reduced one fits",
                   plus(paren(tiny), paren(tiny)), facts)
    near = over(paren(binary("-", paren(ten_to(9999)), lit("1"))), paren(ten_to(9999)))
    nearer = over(paren(binary("-", paren(ten_to(9998)), lit("1"))), paren(ten_to(9998)))
    yield tree_row(LAW, "a comparison whose cross products pass the bound", binary(">", near, nearer), facts)
    for places in (0, 1, 2, 18):
        amount = over(paren(ten_to(9999)), lit("7"))
        rounded = call("round", amount, lit(str(places)), name("HALF_UP"))
        yield tree_row(LAW, f"round of 10^9999 / 7 to {places} places", rounded, facts)
    yield tree_row(LAW, "a comparison of two numbers of 10,000 digits", binary(">", paren(ten_to(9999)), paren(ten_to(9998))), facts)


def power_edges():
    """Powers where a precheck by digits could err: the smallest and the largest base of d digits."""
    for divisor in (17, 20, 25, 33, 99, 100, 101, 303, 625, 909, 999):
        base = "1" + "0" * divisor
        count = 9_999 // divisor  # 10^(divisor * count) has divisor * count + 1 digits
        for exponent in (count, count + 1, -count, -count - 1):
            power_tree = binary("**", lit(base), lit(str(abs(exponent))) if exponent > 0 else unary("-", lit(str(-exponent))))
            yield tree_row(LAW, f"10^{divisor} ** {exponent}", over(power_tree, power_tree))
        largest = lit("9" * (divisor + 1))
        width = math.floor(10_000 / (divisor + 1))
        for exponent in (width, width + 1):
            power_tree = binary("**", largest, lit(str(exponent)))
            yield tree_row(LAW, f"(10^{divisor + 1} - 1) ** {exponent}", binary(">", power_tree, lit("0")))


def drawn_powers(chance):
    """Drawn bases of up to 1,000 digits as facts, with an exponent near the bound."""
    for index in range(40):
        width = chance.randint(2, 1000)
        digits = str(chance.randint(1, 9)) + "".join(chance.choice("0123456789") for _ in range(width - 1))
        fact = digits if chance.random() < 0.5 else digits[:-1] + "." + digits[-1]
        count = max(1, min(600, round(10_000 / math.log10(int(digits)) + chance.randint(-2, 2))))
        exponent = lit(str(count)) if chance.random() < 0.7 else unary("-", lit(str(count)))
        power_tree = binary("**", A, exponent)
        finish = chance.choice([over(power_tree, power_tree), binary("-", power_tree, power_tree), binary(">", power_tree, lit("0"))])
        yield tree_row(LAW, f"drawn power {index}", finish, [("a", fact)])


def folds():
    """Folds that reach the bound in a known step, read through a comparison so the answer stays small."""
    for count, answer in ((15, True), (16, None)):
        text = document("big > 1", inputs=[("n", "integer")],
                        derive=[("big", '{fold: n, seed: "2", step: "acc * acc"}')])
        label = f"a fold of acc * acc over {count} steps, 2^(2^{count})"
        yield row(LAW, label, text, f'{{"n": {count}}}', answer, None if answer else "evaluate")
    for step, steps in (("acc * 10", (9, 10)), ("acc * 2", (33, 34))):
        for count, answer in zip(steps, (True, None)):
            text = document("big > 1", inputs=[("a", "number"), ("n", "integer")],
                            derive=[("big", f'{{fold: n, seed: "a ** 10", step: "{step}"}}')])
            label = f"a fold of {step} over {count} steps from 10^9990"
            yield row(LAW, label, text, f'{{"a": {THOUSAND}, "n": {count}}}', answer, None if answer else "evaluate")


def cases(chance):
    return [*crafted(), *power_edges(), *drawn_powers(chance), *folds()]
