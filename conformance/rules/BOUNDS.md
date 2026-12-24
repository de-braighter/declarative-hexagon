# Bounds of work of the rule language, stated before the run

This file is a pre-registration, in the form of [LAWS.md](LAWS.md). It states three bounds of the work that one rule may cost.
It also states how their cases are generated, what is measured, and when a run fails. It is written before any build has run a case of it.
From the freeze of section 4 on, a change is an amendment at the end of this file, with its date and reason. A line above the amendments must then not be rewritten.

A person decided the three bounds on 2026-12-24, on a decision card: numbers in intermediate steps of at most 10,000 digits, expressions of at most 200 levels, templates evaluated once.
What lies beyond a bound is refused; the bound gets a law of its own and a pre-registration.

## 1. The question

Can a rule, or a fact given to a rule, make a build work without end, or crash it, while the other build answers?

The review of pull request 65 found three ways, each in both builds:

- **Size.** A fold over a count with the step `acc * acc` squares its number at each step, and a fact of a request decides the count. Measured in Node from the seed 2: the count 28 takes 2.5 seconds, and the count 30 crashes with `RangeError: Maximum BigInt size exceeded` after 5 seconds, instead of an answer. Java was not measured; its `BigInteger` admits far larger numbers, so it may run longer. A request can stop a server, as in findings F1 and F2.
- **Depth.** A flat chain such as `1 + 1 + ... + 1` of 100,000 terms parses, and its evaluation overflows the stack of both builds. Nested parentheses overflow the parser.
- **Templates.** A call of a template writes its argument into the body at each `x`, and the argument is evaluated once for each. A body that reads `x` twice, nested 60 times, takes 2^60 evaluations.

An answer has the form of LAWS.md §1: a value as canonical JSON text, or `invalid` with its stage.
"Java" means both Java paths: the interpreter `Kernel.Plan.run` and the class that `RuleSource` generates.

## 2. Hypotheses

- **H1.** On every case of `bounds.jsonl`, Node and both Java paths give the answer of the oracle, each within 2 seconds.
- **H2.** The bounds change no other answer. Every case of `generated.jsonl`, `checks.jsonl`, `cases.jsonl`, `documents.jsonl` and `invalid.jsonl` keeps its expected answer, and the examples in `example/` compile and run as before.

Measured before this file, with Node instrumented outside the repository: the largest number that any operation of those files makes has 1,001 digits.
The deepest compiled expression has 7 levels, with templates written out and parentheses not counted, so the count of section 3.2 may be higher by the parentheses. No case comes near a bound.

## 3. The bounds

[docs/rules.md](../../docs/rules.md) states the language. This section adds three rules to it. The implementing change must write them into docs/rules.md.

### 3.1 W1: the size of a number

Every number that an operation yields must have, in lowest terms, a numerator of at most 10,000 decimal digits and a denominator of at most 10,000 decimal digits. The sign is no digit.
The operations are `+`, `-`, `*`, `/`, `**`, the signs `-a` and `+a`, and `round`.

- A number beyond the bound makes the rule `invalid` at `evaluate`, where the operation is evaluated. A number of exactly 10,000 digits is admitted.
- An intermediate number counts as a final one: `a ** 11 / a ** 11` is invalid when `a ** 11` has more than 10,000 digits, though the quotient is 1.
- An operation that is not evaluated, in a branch that L7 of LAWS.md skips, counts for nothing.
- Facts and literals keep the bound of LAWS.md §3.3, 1,000 digits before or after the point. Comparisons, `utf16Length` and the fields of a record yield no number of their own.
- A build may refuse a power before it computes it, when the power must exceed the bound. It must not refuse a power that stays within it.

### 3.2 W2: the depth of an expression

The depth `d` of an expression text is defined over its form as written, by the grammar of docs/rules.md:

| Form | Depth |
|---|---|
| a literal, a name, `true`, `false`, the rounding words `HALF_UP` and `HALF_EVEN` | 1 |
| `( e )` | 1 + d(e) |
| `-e`, `+e`, `not e` | 1 + d(e) |
| `a op b` for `+ - * / **`, a comparison, `and`, `or` | 1 + max(d(a), d(b)) |
| `a if t else b` | 1 + max(d(a), d(t), d(b)) |
| `e.name` | 1 + d(e) |
| a call of an operation `f(e1, ..., en)`, such as `round`, `has` or `append` | 1 + max(d(e1), ..., d(en)) |
| a call of a template `t(e)` | 1 + d(body of t), where each `x` of the body has depth d(e) |

Associativity decides the grouping, as docs/rules.md states it. `1 + 1 + 1` is `(1 + 1) + 1` and has depth 3; `2 ** 2 ** 2` has depth 3 too.

- Every expression text that the compiler parses must have a depth of at most 200. These are a guard, a derivation, a result, each field of a record of a result, a seed or a finish, the parts `fold`, `seed` and `step` of a fold, and the body of a template where it is called.
- A deeper text makes the document `invalid` at `compile`. A depth of exactly 200 is admitted.
- A template counts with its body written out, so a template cannot hide depth. A template that nothing calls is not parsed, as L13 of LAWS.md states, so its depth is not judged.
- A build must refuse a deep text without overflowing its stack, also a text of 100,000 levels. It may refuse early, once the depth must exceed 200.
- A record and a fold are no levels of an expression. Each of their texts is judged alone.

### 3.3 W3: a template evaluates its argument once

- A call of a template gives the answer of its body with the argument written in at each `x`. This holds as before.
- At each evaluation of the call, the argument is evaluated at most once, and only when the body reads `x` on a path that it evaluates.
- An argument that fails stays without effect where the body does not read it: `t(1 / 0)` with the body `0 if true else x` gives 0. Where the body reads it, the rule is `invalid` at `evaluate`.
- The work this bounds is seen as time. A case whose argument the old way would evaluate 2^99 times must end within 2 seconds.

## 4. The generator

`generator/bounds.py` writes `bounds.jsonl` beside this file, from `generator/bounds_cases.py` and the modules it names. It uses the standard library of Python only and shares no code with either build.
It must not change a module that `generate.py` reads, since the first amendment of LAWS.md froze them.

- **Freeze.** `bounds.py`, the modules it reads and the sha256 of `bounds.jsonl` are recorded in the first amendment of this file before either build runs a case of it.
- **Seed.** The seed is `20261225`. Every case is listed by its group, and a drawn part comes from that seed alone.
- **Boundaries.** Each bound has its cases on both sides: a case at the bound that gives a value, and one beyond it that is `invalid`. Each invalid case has such a control.
- **W1.**
  - Numerators and denominators of exactly 10,000 and 10,001 digits, made by products, quotients, sums with coprime denominators, powers, signs and `round`, with facts of up to 1,000 digits.
  - The power at its edge, where the precheck of a build could err: bases of 1, 2 and 1,000 digits, exponents from -600 to 600, results on both sides of the bound.
  - Folds over a count of `acc * acc` and `acc * 2` from seeds that reach the bound in a known step; an intermediate beyond the bound whose final value is small; a skipped branch with a number beyond the bound.
  - At least 100 cases.
- **W2.**
  - Each form of the table at depth 200 and at 201: parentheses, signs, `not`, each binary operator as a flat chain and as a nested chain, the conditional, a field chain where a record allows one, and the calls of `round` and `utf16Length`.
  - Each kind of text of 3.2: a guard, a derivation, a result, a record field, a fold part and a finish.
  - Templates: a template call at depth 200 and 201, with the depth in the argument, in the body, or in both.
  - A template that nothing calls, deeper than 200, which gives a value.
  - Texts of 10,000 and 100,000 levels of parentheses and of flat chains, which must be refused at `compile` and must not crash. A document whose YAML nests 10,000 levels must be refused at `compile`.
  - At least 100 cases.
- **W3.**
  - Templates nested up to the depth bound, whose bodies read `x` twice or three times, with values known by construction, such as `a * 2^n`.
  - Bodies that read `x` only in one branch, with an argument that fails, in both branches.
  - A template inside the step of a fold, whose argument reads `acc`.
  - Each case of W3 that gives a value has a pair: the same rule with every call written out by hand, in parentheses, where the depth allows, and both have one expected answer.
  - At least 50 cases.
- **The oracle.** Python's integers and `fractions.Fraction` compute every expected number from the construction of its case: the generator knows the value it builds, such as `10^9999`. It counts digits exactly, with `sys.set_int_max_str_digits(0)`, and only for numbers whose bit length leaves it in doubt. It counts the depth of each text by the table of 3.2, from the tree it prints.

Every case has the form of `generated.jsonl`: `id`, `law`, `label`, `document`, `rule`, `facts`, and `expected` or `invalid`. A long text may use the field `pad` of `documents.jsonl`.

## 5. Measure and decision

- **Measure.** For each build and each Java path, the count of cases of `bounds.jsonl` whose answer differs from the expected answer, or that take longer than 2 seconds, by bound and by stage. The runs of H2 count their differences as before.
- **Pass.** Zero differences in Node and in both Java paths on `bounds.jsonl`, and zero on every file of H2.
- **Every case runs.** A crash of a build is a difference of its case and does not stop the run.
- **A difference** is decided as in LAWS.md §5. The bounds of this file decide where docs/rules.md is silent. A case may only be corrected by an amendment that names the case and the reason. No case is removed to make a run pass.

## 6. What this does not claim

- The bounds limit the work of one rule, not of a server. Many rules or many requests at once are a matter of the hosts.
- 2 seconds per case is a measure of this run on its machine, not a guarantee of latency.
- The digits of W1 bound each number. They do not bound a list or a text: a fold over a list of a request may still take as long as the list is long.
- The bound on texts is that of the YAML subset (3,145,728 code points per document). No bound on the count of rules in a document is stated.
- JsonLogic export, compositions and versions are not judged. A JsonLogic export of a template writes its argument at each `x`, so its size may grow as the time did before W3. That export gets its laws when its step begins.

## Amendments
