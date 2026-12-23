# Laws of the rule language, stated before the run

This file is a pre-registration. It states what both builds of the rule kernel must keep, how the cases are generated, what is measured, and when a run fails.
It is written before any generated case has run. An independent review judged version 1 blind on 2026-12-24 ([review-1.md](review-1.md)); this is version 2, which takes in its required changes.
From the freeze of section 4 on, a change is an amendment at the end of this file, with its date and reason. A line above the amendments must then not be rewritten.

Rules decide values, and the software may serve the medical field. A wrong number must be found here, not in use.

## 1. The question

Does the Node.js kernel give exactly the answer that the Java kernel gives, for every rule and every fact that the language admits?

An answer is one of two things:

- a value, written as canonical JSON text with the fields of a record in their order: a number as `{"$number":"n/d"}` or `{"$number":"n"}`, reduced, a Boolean, a text, a list or a record;
- `invalid`, with the stage where the rule fails: `compile` when the document is read, `evaluate` when the rule runs on its facts.

"Java" means both Java paths: the interpreter `Kernel.Plan.run` and the class that `RuleSource` generates. Each case must give its answer in both.
Java names an invalid rule by a message, not a code. The cases compare the stage, and each invalid case has a control (section 4). A reason of its own comes by a later amendment, once both builds name reasons alike.

## 2. Hypotheses

- **H1.** Node gives the answer of every shared case that needs no types from OpenAPI. These are 2,036 of the 2,784 lines of `cases.jsonl`, 1,024 of the 1,031 lines of `checks.jsonl`, and the 10 lines of `invalid.jsonl`.
- **H2.** On every generated case of section 4, Node and both Java paths give the answer of the oracle.
- **H3.** The laws of section 3 hold in both builds on the generated cases.

Left out of H1 until Node reads OpenAPI, by library: `collections` (28 lines of `cases.jsonl`, 7 of `checks.jsonl`), and `renewal`, `renewal15` and `renewal20` (720 lines of `cases.jsonl`). They use schema references such as `library#/components/schemas/Member`. No other case may be left out.

## 3. The laws

### 3.1 The grammar the laws assume

[docs/rules.md](../../docs/rules.md) states the language and decides every dispute. Its section "Grammar" holds what Java implements and what this table repeats:

| From loosest to tightest | Form |
|---|---|
| conditional | `a if test else b`, right-associative; `test` is a disjunction |
| disjunction, conjunction | `or`, then `and`, both left-associative |
| negation | `not a` |
| comparison | one of `< <= > >= == !=` between two sums; comparisons do not chain |
| sum, product | `+ -`, then `* /`, both left-associative |
| sign | `-a` and `+a`, looser than a power: `-2 ** 2 == -4` |
| power | `a ** b`, right-associative, and `b` may carry a sign: `2 ** -1` |
| field | `a.name`, repeated |
| primary | a literal, a name, a call, or `( expression )` |

- A number literal is `[0-9]+(\.[0-9]+)?`: no sign, no exponent, no leading or trailing point. `007` reads as 7.
- A text literal stands in single or double quotes. Its escapes are `\\ \' \" \n \r \t \b \f \a \v`, `\xHH`, `\uHHHH` and `\UHHHHHHHH` up to U+10FFFF. A lone surrogate is admitted. Any other escape and a line break inside a literal are refused.
- White space is what Java's `Character.isWhitespace` admits: it excludes U+00A0, U+2007, U+202F and U+FEFF, and includes U+001C to U+001F.
- YAML gives every scalar as text, as SnakeYAML's composer does; `seed: 0` is the expression `0`. A key twice in one mapping is refused.

### 3.2 Laws

Numbers are exact rationals. `x`, `y` and `z` stand for numbers; `n` for an integer; `p` for decimal places; `E` for an expression that fails when it is evaluated.

| Law | Statement |
|---|---|
| L1 Exactness | `x + y`, `x - y`, `x * y` and `x / y` give the exact rational result. Nothing is rounded until `round` is called. |
| L2 Field | `+` and `*` are commutative and associative, `*` distributes over `+`, `0` and `1` are their identities, `x - x == 0`, and `(x / y) * y == x` for `y != 0`. Each side is evaluated as its own rule, and both answers are equal. |
| L3 Division | `x / 0` is `invalid` at `evaluate`, wherever it is evaluated. |
| L4 Power | `x ** n` is exact for an integral `n` from -600 to 600; `2.0` counts as integral. A power beyond that range, a power that is not integral, and `0 ** n` for `n <= 0` are `invalid` at `evaluate`, also when `n` is a literal. `-x ** n == -(x ** n)`, and `x ** y ** z == x ** (y ** z)`. |
| L5 Rounding | `round(x, p, m)` is a multiple `k / 10^p` with `abs(x - k / 10^p) <= 1 / (2 * 10^p)`. On a tie `HALF_UP` takes the `k` away from zero and `HALF_EVEN` the even `k`. Both are symmetric, `round(-x, p, m) == -round(x, p, m)`, and idempotent. A negative that rounds to zero gives `0`. `p` is a bare digit token from 0 to 18, `018` included; `19`, `2.0`, `-1` and `1+1` are `invalid` at `compile`. |
| L6 Order and equality | For two numbers exactly one of `x < y`, `x == y` and `x > y` holds, and `==` compares exact values, so `0.10 == 0.1`. An integer and a number compare. Ordering anything but numbers, `==` between a text, a Boolean and a number, `==` of a record or a list, and a chained comparison are `invalid` at `compile`. Texts are equal when their code units are equal; no normalisation applies. |
| L7 Laziness | `false and E`, `true or E`, `y if true else E` and `E if false else y` give a value; `E` is never evaluated. |
| L8 Strict derivations | Every derivation is evaluated in its order, even one that nothing reads. A derivation that fails makes the rule `invalid` at `evaluate`. A derivation may read only inputs and earlier derivations. |
| L9 Guard | A guard runs before every derivation. A false guard is `invalid` at `evaluate`. |
| L10 Fold | A fold over a count from 0 to 600 equals that many steps from the seed; `3.0` counts as 3, and another count is `invalid` at `evaluate`. A fold over a list takes its items in order and has no limit of length; its step sees `acc` and `item`, never the list itself. `finish` runs once, after the last step, and sees only `acc`. An empty list as seed needs a declared list as `returns`. |
| L11 Input contract | A missing fact, an additional fact, a fact of another type, `null` for a field that is not nullable, and a label outside its enumeration are `invalid` at `evaluate`. An integer is a value with denominator 1, so `1.0`, `1E+3` and `-0` are integers and `1.5` is not. |
| L12 Return contract | A result outside the declared `returns` is `invalid` at `evaluate`. |
| L13 Compile | An unknown name in an expression that the rule parses, an unknown operation, two branches of different shape, a step that changes the shape of `acc`, a YAML key twice, a derivation that reuses a name, and a text literal that is a direct operand of `==` or `!=` with an enumeration that lacks it are `invalid` at `compile`. A template is parsed where it is called, with `x` alone in scope and no template of its own; a template that nothing calls is not checked. |
| L14 Text | `utf16Length` counts UTF-16 code units: a character outside the basic plane counts 2. `minLength` and `maxLength` of a contract count code points. |
| L15 Reading facts | A number fact keeps every digit of its JSON text, also beyond 17 significant digits, with an exponent such as `1E+3`, and as `-0`. A fact is never read through a floating-point value. |
| L16 Order of fields | The fields of a record keep the order of the document, in the value and in its canonical JSON text. |

A law that the batch and checkpoint step needs is stated now, but judged only when that step lands: a fold over pages gives the answer of the fold over their concatenation, for every partition into pages, empty pages included.

### 3.3 Bounds

- A number other than zero with more than 1,000 digits before or after its decimal point is `invalid` at `evaluate`, as a fact when it is bound and as a literal when it is evaluated. `1E+1000` has 1,001 digits before its point; `0E+1001` is zero and admitted. Java today runs `10^999999999` for `1E+999999999` and does not end, which is finding F1 below. Both builds must refuse such a number by this bound before the run.
- A case must end within 2 seconds in each build. A case that does not is a difference.

## 4. The generator

`generate.py` beside this file writes `generated.jsonl`. It uses the standard library of Python only, so it shares no code with either build.
Its author follows docs/rules.md and this file, not the code of either build. Where those were silent, version 2 states what Java does, and section 5 says who decides a dispute.

- **Freeze.** `generate.py` and the sha256 of `generated.jsonl` are recorded in the first amendment before either build runs a generated case.
- **Seed and size.** The seed is `20261224`. The run draws 5,000 cases. Each law of 3.2 has at least 100 cases, and each of the two answers, value and `invalid`, has at least 1,000.
- **Numbers.** Integers up to 30 digits, decimals with up to 20 places, negatives and zero. Facts also take `-0`, `-0.0`, `1e3`, `1E-0`, `25E-2` and more than 17 significant digits. Ties such as `0.125` and `-0.125` at every `p`, with both parities for `HALF_EVEN`.
- **Expressions.** Trees up to depth 5 over the grammar of 3.1, including `round` with every `p`, `utf16Length` over texts with characters outside the basic plane, escapes in literals, white space such as U+00A0 and U+001F, and records of up to 4 fields.
- **Bounded size.** A power in a generated tree has a literal exponent from -12 to 12, and its base at most 6 digits, except in the cases of the limits of L4.
- **Precedence.** Each tree is printed twice, with the fewest and with full parentheses, and both prints have one expected answer.
- **Failures on purpose.** Every refusal of L3, L4, L5, L6, L8 to L13 and 3.3. Each invalid case has a control: a case that differs in one place and gives a value.
- **Laws as pairs.** For L2, L4, L5 and L6 the generator writes both sides of a law as two cases with one expected answer.
- **The oracle.** `fractions.Fraction` computes each expected number from integers that a strict reader of its own gives, never from `Fraction(text)`, and a rounding of its own by integer division computes `round`. JSON facts are read with `parse_int` and `parse_float` that keep their text.

Every case of `generated.jsonl` has the form of `cases.jsonl` and `invalid.jsonl`, with the rule document as text in `document`.

## 5. Measure and decision

- **Measure.** For each build and each Java path the count of cases whose answer differs from the expected answer, by law, by stage and by file; and the share of invalid answers.
- **Comparison.** A value is compared as its canonical JSON text, so the order of fields counts.
- **Pass.** Zero differences in Node and in both Java paths, on every file of H1 and on all 5,000 generated cases, with the minimum counts of section 4.
- **Every case runs.** A difference does not stop the run; all differences are reported.
- **A Java difference** blocks the merge of the Node kernel. docs/rules.md decides whether Java or the oracle is wrong. Where it is silent, a person decides by an amendment that changes docs/rules.md, and the fault is then fixed in Java or in the oracle in the same slice.
- **A Node difference** is a fault of Node and is fixed before its pull request merges.
- **No case is removed** to make a run pass. A case may only be corrected by an amendment that names the case and the reason.

## 6. What this does not claim

- It does not claim general DMN conformance, nor that the rules of the examples are good policy.
- 5,000 drawn cases do not prove the laws for every input. They test them where a fault is likely: ties, limits, laziness, precedence and large numbers.
- An invalid case that fails for another reason in the same stage still passes until reasons are compared. The controls narrow this, but do not close it.
- Compositions, versions with fingerprints, JsonLogic, the decision archive and types from OpenAPI get laws of their own when their step begins.

## 7. Findings

- **F1** (2026-12-24, review 1). A number fact with a large exponent, such as `1E+999999999`, makes Java compute `10^999999999` (`Kernel.java`, `Rational.parse`), so a decision does not end. A fact from a request can stop a server. The bound of 3.3 fixes it in both builds; Java refuses such a number in `Rational.parse` before it expands it.

## Amendments

None yet.
