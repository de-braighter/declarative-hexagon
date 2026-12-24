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
Counted by the table of section 3.2, the deepest expression text has 12 levels in the shared case files and 10 in `example/`, as the blind review measured it. No case comes near a bound.

## 3. The bounds

[docs/rules.md](../../docs/rules.md) states the language. This section adds three rules to it. The implementing change must write them into docs/rules.md.

### 3.1 W1: the size of a number

Every number that an operation yields must have, in lowest terms, a numerator of at most 10,000 decimal digits and a denominator of at most 10,000 decimal digits. The sign is no digit.
The operations are `+`, `-`, `*`, `/`, `**`, the signs `-a` and `+a`, and `round`.

- A number beyond the bound makes the rule `invalid` at `evaluate`, where the operation is evaluated, also when every operand is a literal. A number of exactly 10,000 digits is admitted.
- Only the reduced result counts. A sum whose unreduced denominator passes the bound is admitted when its reduced one fits, and a comparison counts no cross product.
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
| a call of a template `t(e)` | 1 + max(d(e), d(body of t)), where each `x` of the body has depth d(e) |

Associativity decides the grouping, as docs/rules.md states it. `1 + 1 + 1` is `(1 + 1) + 1` and has depth 3; `2 ** 2 ** 2` has depth 3 too.

- Every expression text that the compiler parses must have a depth of at most 200. These are a guard, a derivation, a result, each field of a record of a result, a seed or a finish, the parts `fold`, `seed` and `step` of a fold, and the body of a template where it is called.
- A deeper text makes the document `invalid` at `compile`. A depth of exactly 200 is admitted.
- A template call counts its argument and its body as the table does, so neither can hide depth: a body that ignores `x` still counts its argument. A template that nothing calls is not parsed, as L13 of LAWS.md states, so its depth is not judged.
- A build must refuse a deep text without overflowing its stack, also a text of 100,000 levels. It may refuse early, once the depth must exceed 200.
- A record and a fold are no levels of an expression. Each of their texts is judged alone.

### 3.3 The nesting of a document

A rule document whose YAML collections nest more than 50 levels is `invalid` at `compile`. This is the default of SnakeYAML, which Java reads with; Node must refuse such a document too.
No valid rule nests deeper than about 6 levels, as SnakeYAML counts them, so the bound decides no answer that the shape of a rule would not; it keeps a build from reading a deep document past its stack.

### 3.4 W3: a template evaluates its argument once

- A call of a template gives the answer of its body with the argument written in at each `x`. This holds as before.
- At each evaluation of the call, the argument is evaluated at most once, and only when the body reads `x` on a path that it evaluates.
- An argument that fails stays without effect where the body does not read it: `t(1 / 0)` with the body `0 if true else x` gives 0. Where the body reads it, the rule is `invalid` at `evaluate`.
- The work this bounds is seen as time. A case whose argument the old way would evaluate 2^99 times must end within 2 seconds.

## 4. The generator

`generator/bounds.py` writes `bounds.jsonl` beside this file, from `bounds_digits.py`, `bounds_depth.py` and `bounds_templates.py`, with `bounds_tree.py`, `bounds_value.py` and `bounds_row.py`. It uses the standard library of Python only and shares no code with either build.
It must not change a module that `generate.py` reads, since the first amendment of LAWS.md froze them.

- **Freeze.** `bounds.py`, the modules it reads and the sha256 of `bounds.jsonl` are recorded in the first amendment of this file before either build runs a case of it.
- **Seed.** The seed is `20261225`. Every case is listed by its group, and a drawn part comes from that seed alone.
- **Boundaries.** Each bound has its cases on both sides: a case at the bound that gives a value, and one beyond it that is `invalid`. Each invalid case made on purpose has such a control. A drawn power may be invalid by chance; it keeps the oracle's answer and has no control, as in LAWS.md §4. The huge texts and deep documents of W2 and §3.3 have none either, since no text of their form at their size is valid.
- **W1.**
  - Numerators and denominators of exactly 10,000 and 10,001 digits, made by products, quotients, sums with coprime denominators, signs and `round`, with facts of up to 1,000 digits.
  - A sum whose unreduced denominator passes the bound and whose reduced one fits, and a comparison whose cross products pass it.
  - The power at its edge, where the precheck of a build could err: bases `10^k` from 18 to 1,000 digits with the exponents `n` and `n + 1` around `k * n = 9,999`, positive and negative; and bases `10^d - 1` with `d * n` around 10,000.
  - 40 drawn bases of 2 to 1,000 digits as facts, with an exponent near the bound. A base of one digit cannot reach the bound below the exponent 600, so it is not drawn.
  - Folds over a count of `acc * acc` from 2, and of `acc * 10` and `acc * 2` from `10^9990`, on both sides of the step that passes the bound; an intermediate beyond the bound whose final value is small; a skipped branch, a skipped operand of `and` and of `or` with a number beyond the bound, each with the same operand evaluated as its control.
  - At least 100 cases.
- **W2.**
  - Each form of the table at depth 200 and at 201: parentheses, signs, `not`, each binary operator as a flat chain and as a nested chain, each comparison, the conditional, signs in an exponent, the calls of `round`, `utf16Length`, `has` and `isNull`, and `acc.a` in a fold. `append` needs a list type from OpenAPI and is not generated.
  - Each kind of text of 3.2: a guard, a derivation, a result, a record field, a fold part and a finish.
  - Templates: a call at depth 200 and 201, with the depth in the argument, in the body, or in both; a body that ignores `x` with a deep argument; nested calls.
  - A template that nothing calls, of 301 and of 100,000 levels, which gives a value.
  - Texts of 10,000 and 100,000 levels of parentheses, signs, `not` and flat sums, refused at `compile` without a crash; documents that nest 50, 51 and 10,000 levels.
  - 25 drawn mixes of forms at 200 and at 201.
  - At least 100 cases.
- **W3.**
  - Templates nested up to the depth bound, whose bodies read `x` twice or three times, with values known by construction, such as `a * 2^n`.
  - Bodies that read `x` only in one branch, with an argument that fails, in both branches.
  - A template inside the step of a fold, whose argument reads `acc`.
  - Nested calls of up to 5 levels, every laziness case and the folds of a single call each have a pair: the same rule with every call written out by hand, in parentheses, with one expected answer.
  - At least 50 cases.
- **Python.** The freeze records the version of Python, since `random` does not promise the same draws across versions.
- **The oracle.** Python's integers and `fractions.Fraction` compute every expected number. It evaluates the tree it prints, by its own evaluator with W1 applied after each operation and W3's lazy argument. It counts digits exactly, with `sys.set_int_max_str_digits(0)`, and only for numbers whose bit length leaves it in doubt. It counts the depth of each text by the table of 3.2, from the tree it prints.

Every case has the form of `generated.jsonl`: `id`, `law`, `label`, `document`, `rule`, `facts`, and `expected` or `invalid`. A long text may use the field `pad` of `documents.jsonl`.

## 5. Measure and decision

- **Measure.** For each build and each Java path, the count of cases of `bounds.jsonl` whose answer differs from the expected answer, or that take longer than 2 seconds, by bound and by stage. The time is the wall time that the runner measures for one case, from reading its document to its answer, in one process. The runs of H2 count their differences as before; for `example/`, the measure is that the existing example tests of both builds pass unchanged.
- **A case that hangs.** The Java runner stops a case after 10 seconds and counts it as a difference. Node cannot stop a running case from its own thread, so a hanging case in Node ends the run by the time limit of the CI job, and the cases after it do not run. Such a run fails.
- **Pass.** Zero differences in Node and in both Java paths on `bounds.jsonl`, and zero on every file of H2.
- **Every case runs.** A crash of a build is a difference of its case and does not stop the run.
- **A difference** is decided as in LAWS.md §5. The bounds of this file decide where docs/rules.md is silent. A case may only be corrected by an amendment that names the case and the reason. No case is removed to make a run pass.

## 6. What this does not claim

- The bounds limit the work of one rule, not of a server. Many rules or many requests at once are a matter of the hosts.
- 2 seconds per case is a measure of this run on its machine, not a guarantee of latency.
- The digits of W1 bound each number. They do not bound a list or a text: a fold over a list of a request may still take as long as the list is long.
- The bound on texts is that of the YAML subset (3,145,728 code points per document). No bound on the count of rules in a document is stated.
- Compositions, versions and JsonLogic are not judged.
- The bound of §3.3 covers rule documents only. Java reads OpenAPI documents with the same reader and its limit of 50, while a valid OpenAPI schema may nest deeper; how Node reads them belongs to the declarations, and that difference is left open for them.
- The identity of a compiled plan, which Java digests from its expression tree for checkpoints, changes for a rule with a template that reads `x` more than once, since that call is now a node of its own. No answer changes with it; a checkpoint written before must be started again.

## Amendments

### Amendment 1: the freeze (2026-12-24)

The blind review of `review-bounds-1.md` and its re-check judged this file and the generator, and the re-check allows the freeze. Its should findings are taken in above.
No build has run a case of `bounds.jsonl` before this amendment. The working tree held implementations of the bounds in Java and Node, which ran only the files of H2.

- The sha256 of `bounds.jsonl` is `4f09ad6f2259deeec250ee905c8c5ae9b67518ae1da5acdb27f27a345e4a8c45`.
- It holds 352 cases: W1 138, W2 151, W3 63; 192 values, 79 `invalid` at `evaluate`, 81 at `compile`.
- Python 3.13.18 wrote it. The sha256 of each module of the generator:
  - `bounds.py` `806e363e6604bea7b82fbe6edf151c8a92d866a44b605156b180026000b25dc5`
  - `bounds_depth.py` `b1ec01d7f003728147f9dee416dd04d74b57425be52e7844d086f0ea63717c21`
  - `bounds_digits.py` `37fac66c5699f78b205aa628208ac8006f15b15a4a1171e06f9a0c04c0972749`
  - `bounds_row.py` `a9003409eedb5bb2f2ebeb8cf9c6637c52d967d897e4881f803c15809437952f`
  - `bounds_templates.py` `17b77d2f915336efb8846174990e256e2806f05acf27901a85aa22afc1fa83ec`
  - `bounds_tree.py` `7f83ba955b944182304793d16c008f4001792ab60283feba8c7f4a36bf0c33df`
  - `bounds_value.py` `7c67d4b546cb369aa69a7bf3c0ac9c699ff153491c3ce08e7d51d8c57ce7a7dc`

### Amendment 2: the run and its finding (2026-12-24)

- **Node.** 0 differences on the 352 cases, each within 2 seconds. Every file of H2 kept its answers: `npm test` passes 137 of 137.
- **Java, first run.** The interpreter answered, but the test could not compile the generated classes: javac overflowed its stack on the code of a rule of depth 200, and an earlier attempt did not end within 10 minutes. This is finding F4 below.
- **Java after the fix.** 0 differences on the 352 cases, in the interpreter and in the generated class, each within 2 seconds. The full suite passes, 1,164 tests with the database tests skipped; H2 holds.
- No case was changed or removed.

## Findings

- **F4** (2026-12-24, the run). The generated Java of a deep rule nests one call per level. javac attributed its conditionals and lambdas speculatively at each level of overload resolution, which overflowed its stack. `RuleMethod` now casts each conditional and lambda, so each is attributed once, and the test compiles the generated classes in a thread with a stack of 512 MiB. A build of a generated application with a rule near depth 200 may need a larger stack for javac too, such as `-J-Xss512m`. That is stated, not measured.
- **F5** (2026-12-24, the code review of the pull request). A template whose body tests its argument by `has(x)` or `isNull(x)` was refused at compile in both builds, though §3.4 keeps it as before. The count of the reads of `x` parsed the body with a bare stand-in for `x`, and `has` needs a field. When the argument is a field `owner.f`, the template node now evaluates `owner` once and its body reads `f` of it, so `has(x)` still sees a field. `documents.jsonl` holds the cases `d031` to `d034`, which both builds run on both Java paths. No frozen case could see this, since none tests `x` by `has` or `isNull`.
- **Limit of W1** (2026-12-24, the same review). W1 bounds the size of each number, not the time of its arithmetic. A fold of 600 steps over numbers of about 9,000 digits each stays within W1 and took 11 s in Java; Node's Euclidean greatest common divisor is about 9 times slower there. §6 already says the 2 seconds are no latency guarantee; a faster divisor in Node is left to a later change.
