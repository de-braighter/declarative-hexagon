# Review 2 of the generator and its oracle, blind

An independent reviewer, a model session that had not written the generator, judged LAWS.md version 3 and `generator/*.py` on 2026-12-24.
It judged them against docs/rules.md and LAWS.md alone. It read no code of either build and ran no build on a generated case.
It edited no file but this one.

## Verdict

**Do not freeze yet.** The oracle computes every drawn answer that the reviewer recomputed correctly, and the file is deterministic.
Three required changes remain: two break the control rule of LAWS §4, and one answer contradicts L12 as written.
Each fix is small. After the fixes and a person's answer to the questions under S10, the file may be frozen.

## What was checked

- **Determinism.** Two runs in fresh copies, and the checked-in file, give one sha256: `bc4a4c2d0b05a4aa925225877ebcddf8956b8accffe9a6eeeac9ea109c6f6a42`, with Python 3.13.18.
- **Counts.** 5,000 cases; 3,961 values and 1,039 invalid; every law of 3.2 has at least 100; `bounds` has 50.
- **Recomputation.** The reviewer wrote its own checker, which imports nothing from the generator. It reads the YAML subset itself and lexes and parses each expression by the grammar of docs/rules.md.
  It reads facts through `decimal.Decimal`, rounds HALF_EVEN by `Fraction.__round__`, rounds HALF_UP by a floor, and counts UTF-16 units by encoding.
- **Result.** 4,837 of 5,000 answers agree. Every drawn case agrees, including all 1,300 L1 prints with the fewest and with full parentheses.
  The other 163 are the 80 type refusals of L6 and the 81 hand-written L13 documents, which the checker cannot judge, and two facts `1E+2147483647` that overflow its Decimal.
  The reviewer checked those 163 by hand.
- **Pairs.** All 300 L2 pairs, 100 L5 symmetry pairs, 650 L1 print pairs and 100 power precedence pairs give equal answers. Each literal and fact pair of the power limits agrees.
- **Controls.** All 30 entries of `CONTROL_ANSWERS` and the 7 of `CONTROL_FACTS` are correct by hand.

## Required changes (must)

| # | Finding | Where | Example | Fix |
|---|---|---|---|---|
| M1 | The L8 and L9 pairs draw new facts for each side. A control then differs in two places, and a guard and its negation are not judged on one set of facts. | `rules_cases.py:20-23`, `:33-35` | `g3800` and `g3801` have other facts; `g3946` and `g3947` are both invalid, so neither guard was false on purpose. 50 of 50 pairs differ in facts, in each law. | Draw the facts once per pair, before the loop over the two sides. |
| M2 | Several cases invalid on purpose have no control that differs in one place. LAWS §4 also leaves L14 out of its list of failures on purpose. | `logic_cases.py:250-258`, `numbers_cases.py:73-85`, `rules_cases.py:39`, LAWS §4 | The 16 refused text literals, such as `g3630` `utf16Length('\q')`, have no control. `2 ** 601` and the counts `601`, `-1`, `2.5`, `1E+3` rely on chance draws elsewhere. The white space refusal changes the character and the spacing. | Pair each refusal with a control: `'\q'` with `'\\q'`, `601` with `600`, `1<NBSP>+ 2` with `1 + 2`. Add L14 to the list in §4. |
| M3 | Document 28, `returns: boolean` with `result: "1"`, expects `compile`. L12 says a result outside `returns` is `invalid` at `evaluate`, and L13 does not name it. | `compile_cases.py:152` | The reviewer's checker, following L12, answers `evaluate`. | A person decides. Either add a static return mismatch to L13 by the text of version 3, or expect `evaluate`. |

## Changes that should be made (should)

- **S1. L12 refusals that are no refusals.** 14 of the 50 cases labelled "a fraction as integer" give a value, since `a = 10k + 1` can be divisible by 3, 7 or 9.
  Example: `g4502`, `a / 3` with `a = 532821`, gives 177607. Fix at `rules_cases.py:112`: draw `a` until it is not divisible by the divisor.
- **S2. Bounded size is not kept as LAWS §4 states.** A base reaches 26 digits, 6 before and 20 after the point, through `small_literal`.
  The precedence cases reach the exponent `2 ** 6 = 64`. Example: `g0016` holds `(-5.6186539) ** -9`. Fix `draw.py:218` to 6 digits in all, or restate §4.
- **S3. Missing sides of laws.** L5 has no pair for idempotence and no case of a negative that rounds to `0`. L6 has no pairs of law sides, such as `x < y` against `y > x`.
  L6 has no `==` of a record, which a record fold can give as `acc == acc`. No case compares an integer contract with a number contract.
- **S4. Coverage is not asserted.** Ties at p = 10 with an odd kept digit are missing, so HALF_EVEN lacks one parity there. `require_counts` checks neither coverage nor controls nor the minimum of 50 bounds.
  Fix: draw the tie cells as a full product of places, modes, signs and parities; then assert the claims of §4.
- **S5. No drawn decimal has a fraction that starts with zero.** `digits(rng, count)` never begins with 0, so `1.05` is never drawn as a literal.
  Of 3,185 literal fractions in L1, L2 and L16, none starts with zero. A reader that drops such a zero would pass every tree. Fix `draw.py:215` and `:277`.
- **S6. Refused documents and their intent.** Document 3, seed `true` and step `acc + 1`, fails as arithmetic on a Boolean, not as a step that changes the shape of `acc`.
  Add seed `0` with step `acc > 0`. Add a template that nothing calls and that would fail, with a value. Documents 10, 24 and 26 differ from their controls in more than one place.
- **S7. A zero with a huge exponent.** The zero exemption of 3.3 is where F1 can return. The oracle itself would run `10 ** 999999999` for `0E+999999999` at `exact.py:129`.
  Add `0E+999999999` and `0E-999999999` as facts, and let the oracle answer zero before it expands the exponent.
- **S8. Parts of laws that no case reaches.** The list folds of L10, `minLength` of L14 and nullable fields of L11 need types from OpenAPI.
  The list fold of `checks.jsonl` is in `collections`, which H1 leaves out. LAWS §6 must say that H3 does not judge these parts.
- **S9. The Python version.** The module `random` does not promise that `randint`, `choice` and `sample` stay the same across versions. The freeze must record the version, 3.13.18 here.
- **S10. Decisions that docs/rules.md does not state.** A person must confirm each, by an amendment of docs/rules.md, before the freeze or under LAWS §5:
  1. An input named `acc` is refused at compile (document 8). Neither docs/rules.md nor a shared case says so.
  2. An empty enumeration and a label twice are refused at compile (documents 21 and 22).
  3. `has(1)` is refused at compile (document 16).
  4. A Boolean fold source is refused at compile, while L10 says another count fails at evaluate (document 25).
  5. `not 1`, `1 and true`, `1 if 1 else 2` and `-true` are refused at compile. They count under L6, which does not state them.
  6. A repeated sign such as `--6352985959` (`g0182`) or `-+b` (`g0250`) is two signs. 32 documents hold one.
  7. Hexadecimal digits of an escape may be lower case, as in `'\xe9\u20ac'`.
  8. A fold's step reads the rule's other inputs, such as `a` in L10. docs/rules.md names only `acc` and `item`.
  9. `0 ** 0` is invalid. LAWS L4 states it; docs/rules.md does not.
- **S11. The digit bound by text or by value.** `decimal_of` counts trailing zeros after the point. So `1.` followed by 1,001 zeros is refused, and `10E-1001` too, though its value has 1,000 places.
  No case reaches this today. docs/rules.md must say whether the digits of the text or of the value count, and a case of each kind should follow.

## Small things (nit)

- **N1.** Names are abbreviations: `rng`, and the tags `num`, `bin`, `cmp`, `neg`, `pos`, `len`, `str`, `in`. Some functions are participles: `rounded`, `wrapped`, `evaluated`, `controlled`.
- **N2.** `assert` guards the counts (`generate.py:45-48`) and trichotomy (`logic_cases.py:159`). `python3 -O` would skip them; raise instead.
- **N3.** `compile_cases.controlled` builds a row with `compile_invalid=True` and then deletes `invalid` (`compile_cases.py:180-182`). Give `case` an argument for a hand-set answer.
- **N4.** The docstring of `field_order` claims records in a fold's seed and finish (`logic_cases.py:277`). The function makes none.
- **N5.** `power_precedence` builds 200 rows and keeps the first 100 (`numbers_cases.py:91-97`). Loop 25 times instead, or say why.
- **N6.** A fact `NaN` raises `ValueError`, not `Invalid` (`exact.py:119-120`, `rules.py:186`). No case holds one, but the oracle would stop.
- **N7.** Some controls change more than needed: `true < false` against `1 < 2`, and an L11 control that drops `extra` and changes a value.
- **N8.** `rules.py:211` imports `value_of` inside a function to break a cycle of imports. Move `evaluated` into `trees.py`.
- **N9.** Consider `1E+2147483648`, one past the scale of a 32-bit integer, beside `1E+2147483647`.

## What was found sound

- Exact arithmetic, the strict reader of literals and facts, `-0`, exponents, more than 17 significant digits, and the 1,000-digit bound with zero exempt.
- Powers from -600 to 600, `2.0` as integral, `0 ** n` for `n <= 0`, division by zero, and both rounding modes at 0 to 18 places.
- Laziness of `and`, `or` and `if`; strict derivations; field order of records; UTF-16 length and equality of texts written apart.
- The printing with the fewest parentheses keeps the meaning of the full print under the grammar, as an independent parser confirmed on every tree.
- The YAML documents escape every character beyond ASCII, so a reader of YAML 1.1 and one of 1.2 see one text.
- Every file has at most 147 lines.

## What this review does not claim

It does not claim that the laws are complete, nor that either build is right. It judged no case against a build.
The reviewer's checker lies outside the repository and is not part of the freeze.

## Re-check of the fixes

The same reviewer judged the fixes on 2026-12-24, blind as before. It read LAWS.md version 4, docs/rules.md and `generator/*.py`, and no code of either build.

### Verdict

**Freeze.** Every must and should finding of this review is fixed or stated, and no new must finding came up.
The freeze amendment should record the sha256 below and Python 3.13.18, which `generate.py` now prints.

### What was checked

- **Determinism.** Two runs in fresh copies and the checked-in file give `b7e7d66fd7b85b58a5ddfb7f56e00101efd880f13b0a816996a3d52b563f691d`.
- **Counts.** 5,000 cases; 3,891 values and 1,109 invalid; every law has at least 100; `bounds` has 50.
- **Recomputation.** The reviewer's own checker agrees on 4,836 answers, including every drawn case. Of the 164 others, 80 are type refusals of L6 and 76 are hand-written L13 documents, checked by hand.
  The last 8 are bounds. Four overflow the checker's Decimal. Four count digits by value, while docs/rules.md now counts them as written; by that text the oracle is right.
- **M1.** Each L8 and L9 pair has one set of facts. No L8 control fails.
- **M2.** Each refused text literal, power limit, fold count and white space character has a control that differs in one place. No refused side gives a value, and no control fails.
- **M3.** docs/rules.md and L13 now say that a result of another shape than `returns` is refused when the document is read. L12 keeps the bounds.
- **S1 to S7.** No L12 refusal gives a value. No base exceeds 6 digits. Idempotence, to-zero and converse pairs agree. All 152 tie cells are present.
  188 L1 documents hold a fraction that starts with zero. Documents 3, 10, 24, 26 and 30 and the 31 control answers are correct by hand. The new bounds cases give the answers that docs/rules.md states.
- **S8 and S10.** LAWS §6 names the parts that no case reaches. docs/rules.md states the 11 edge cases, and L13 lists them.

### New findings

- **nit.** A rename reached a label: the 50 L12 controls read "rounding_of as integer" (`rules_cases.py:137`). Labels are frozen with the file, so fix it now or leave it.
- **nit.** In 10 of the 50 L9 pairs both sides fail, mostly because the derivation `1 / a` meets a fact `0` or `-0`. Those pairs do not show a false guard.
  They count as failures by draw, which LAWS §4 admits.
