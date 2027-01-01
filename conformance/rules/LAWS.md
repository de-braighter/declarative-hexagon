# Laws of the rule language, stated before the run

This file is a pre-registration. It states what both builds of the rule kernel must keep, how the cases are generated, what is measured, and when a run fails.
It is written before any generated case has run. An independent review judged version 1 blind on 2026-12-24 ([review-1.md](review-1.md)); version 2 took in its required changes. Version 3 stated where the generator lies and which invalid cases have a control. Review 2 judged it blind ([review-2.md](review-2.md)); this is version 4, which takes in its required changes and the edge cases that a person fixed in docs/rules.md.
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
| L12 Return contract | A result of the shape of `returns` but outside its bounds, such as a fraction for `integer`, is `invalid` at `evaluate`. |
| L13 Compile | An unknown name in an expression that the rule parses, an unknown operation, two branches of different shape, a step that changes the shape of `acc`, a YAML key twice, a derivation that reuses a name, a text literal that is a direct operand of `==` or `!=` with an enumeration that lacks it, a result whose shape differs from `returns`, an input named `acc` or `item`, an empty enumeration or a label twice, `has` of anything but a field, a Boolean fold count, and an operand of `not`, `and`, `or`, the test of `if` or a sign of the wrong type are `invalid` at `compile`. A template is parsed where it is called, with `x` alone in scope and no template of its own; a template that nothing calls is not checked. |
| L14 Text | `utf16Length` counts UTF-16 code units: a character outside the basic plane counts 2. `minLength` and `maxLength` of a contract count code points. |
| L15 Reading facts | A number fact keeps every digit of its JSON text, also beyond 17 significant digits, with an exponent such as `1E+3`, and as `-0`. A fact is never read through a floating-point value. |
| L16 Order of fields | The fields of a record keep the order of the document, in the value and in its canonical JSON text. |

A law that the batch and checkpoint step needs is stated now, but judged only when that step lands: a fold over pages gives the answer of the fold over their concatenation, for every partition into pages, empty pages included.

### 3.3 Bounds

- A number other than zero with more than 1,000 digits before or after its decimal point is `invalid` at `evaluate`, as a fact when it is bound and as a literal when it is evaluated. `1E+1000` has 1,001 digits before its point; `0E+1001` is zero and admitted. Java today runs `10^999999999` for `1E+999999999` and does not end, which is finding F1 below. Both builds must refuse such a number by this bound before the run.
- A case must end within 2 seconds in each build. A case that does not is a difference.

## 4. The generator

`generator/generate.py` writes `generated.jsonl` beside this file, from the modules of `generator/`. It uses the standard library of Python only, so it shares no code with either build.
Its author follows docs/rules.md and this file, not the code of either build. Where those were silent, version 2 states what Java does, and section 5 says who decides a dispute.

- **Freeze.** `generate.py` and the sha256 of `generated.jsonl` are recorded in the first amendment before either build runs a generated case.
- **Seed and size.** The seed is `20261224`. The run draws 5,000 cases. Each law of 3.2 has at least 100 cases, and each of the two answers, value and `invalid`, has at least 1,000.
- **Numbers.** Integers up to 30 digits, decimals with up to 20 places, negatives and zero. Digits after a point may begin with zero, as in `1.05`. Facts also take `-0`, `-0.0`, `1e3`, `1E-0`, `25E-2` and more than 17 significant digits. Ties such as `0.125` and `-0.125` at every `p`, with both parities for `HALF_EVEN`.
- **Expressions.** Trees up to depth 5 over the grammar of 3.1, including `round` with every `p`, `utf16Length` over texts with characters outside the basic plane, escapes in literals, white space such as U+00A0 and U+001F, and records of up to 4 fields.
- **Bounded size.** A power in a generated tree has a literal exponent from -12 to 12, and its base at most 6 digits in all, except in the cases of the limits of L4. The precedence cases of L4 nest a power of at most `2 ** 3` as an exponent.
- **Precedence.** Each tree is printed twice, with the fewest and with full parentheses, and both prints have one expected answer.
- **Failures on purpose.** Every refusal of L3, L4, L5, L6, L8 to L14 and 3.3. Each case made invalid on purpose has a control: a case that differs in one place and gives a value.
- **Failures by draw.** A drawn tree or fact may be invalid by chance, such as a quotient whose divisor evaluates to zero. Such a case keeps the oracle's answer and has no control. They count towards the invalid answers of section 5.
- **The bound.** The cases of 3.3 are counted under `bounds`, not as a law of 3.2; they number at least 50.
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
- Some parts of the laws need types from OpenAPI and get no generated case: the list folds of L10, `minLength` and `maxLength` of L14, and nullable fields of L11. `==` of a record or a list is not generated either. H3 does not judge these parts.
- Compositions, versions with fingerprints, JsonLogic, the decision archive and types from OpenAPI get laws of their own when their step begins.

## 7. Findings

- **F1** (2026-12-24, review 1). A number fact with a large exponent, such as `1E+999999999`, makes Java compute `10^999999999` (`Kernel.java`, `Rational.parse`), so a decision does not end. A fact from a request can stop a server. The bound of 3.3 fixes it in both builds; Java refuses such a number in `Rational.parse` before it expands it.

## Amendments

### Amendment 1: the freeze (2026-12-24)

- **Why.** Review 2 judged the generator blind and re-checked its fixes; its verdict is to freeze ([review-2.md](review-2.md)). No build has run a generated case.
- **The edge cases.** Where docs/rules.md was silent, stibe chose on 2026-12-24 that the rules behave as Java behaves today. docs/rules.md now states the eleven cases of review 2, S10, M3 and S11, and the generated cases check each one.
- **The file.** The sha256 of `generated.jsonl` is `749ad49e8b93767ab6b6db8b49d8a7957af52b7f663a8e532fda30c4be82c8a2`. It holds 5,000 cases: 3,891 values and 1,109 invalid.
- **The generator.** It was run with Python 3.13.18, since the module `random` does not promise the same draws across versions. Its files:
  - `generator/case.py`: `32200032a1e5c296f3a01f6f91069fbef0822313b7358df34cfb64b823483fb1`
  - `generator/compile_cases.py`: `334b36fcffbeb06149d6834b667c3b5a1738659f60a1600662f04793694c9db0`
  - `generator/draw.py`: `3d8b96f997b3aeac77c6d7e2b72bf6ac2233dabe42c97a081b233d6834e74cc6`
  - `generator/exact.py`: `32d669d04889d34a4679f0b3906a878a4827fb7b13380618acd56a8390761238`
  - `generator/generate.py`: `b475d7b65893d8c34d95f1b8608f1c4c2ec22454e998dff6ad03370080e33f09`
  - `generator/logic_cases.py`: `81aedd8217ba6cd398ae1736079402cd5bce118d3e98e7534cdd8daadc601a79`
  - `generator/numbers_cases.py`: `3e9af0d38c4824ba926659921271d8ff15a86a59ac8ca27fcbab614b6265a8bc`
  - `generator/rules.py`: `12d132b6b40b9920f31c2fda1046b932711a043334f4bc99a72dcb273d465d97`
  - `generator/rules_cases.py`: `c0608339496cff5fbcf85ce8b8f6d5b55588086d6ad8bdd0ca38e4c307cf9a3a`
  - `generator/trees.py`: `703ca49fee76257b1346260900c1e91b6f0929b6d73bc8da01566a26e5623c01`
- **From here.** A case may change only by a further amendment that names it and the reason (section 5).

### Amendment 2: the run and its findings (2026-12-24)

- **Why.** This records the first run of the frozen cases, as section 5 measures it. No generated case was changed.
- **Node, first run.** One case crashed the run: the fact `0E+999999999` made Node expand `10^999999999`. This is finding F2 below. After the fix Node gave 0 differences on all 5,000 cases.
- **Java, by hand before its run.** F2 holds in Java too. `0E+999999999` throws `ArithmeticException`, not an invalid answer, and `0E+99999999` kept one parse busy for more than 60 seconds. It was fixed before Java ran the generated cases.
- **Java, first run.** 11 differences.
  - 3 were finding F3: the generated class of a text literal with a lone surrogate (`'\uD800'`, L14) could not be written.
  - 8 came from the test harness, not the kernel: Jackson's tree stripped trailing zeros, so `10E-1001` and `1.` with 1,001 zeros reached the kernel shortened (4 cases on both paths). The runner now hands numbers on exactly, and it lets Jackson read numbers of more than 1,000 characters.
- **Java, after the fixes.** 0 differences on both paths, the interpreter and the generated class. The whole Java suite passes: 878 tests.
- **Each case within its time.** No case took more than 2 seconds in either build.
- **H1.** `checks.jsonl` gained 3 cases of F2, so H1 now counts 1,027 of 1,034 checks.
- **F2** (2026-12-24, the run). A zero is exempt from the bound of 3.3, but both builds still expanded its exponent. So the fact `0E+99999999` could stop a server, as F1 could. Both builds now answer zero before they look at the exponent, and the oracle does too (review 2, S7).
- **F3** (2026-12-24, the run). `Names.string` of the Java generator wrote every character of a text as it was. A lone surrogate cannot be written as UTF-8, so the generator failed. It now writes every unit beyond printable ASCII as a Unicode escape.
- **A limit of this run.** The HTTP adapters read numbers through Jackson, which refuses a number of more than 1,000 characters and may strip zeros in a tree. Whether they keep every digit, as L15 asks, belongs to slice S3.

### Amendment 3: the review of the run (2026-12-24)

- **Why.** An independent code review of the pull request ran both builds on inputs that the frozen cases do not reach. No generated case was changed.
- **YAML read apart.** Node read YAML 1.2 and Java SnakeYAML's 1.1. They differed on NEL, on control characters, on the escapes `\/` and a backslash before a tab, on scalars over several lines, on the count of aliases and on the size of a document. docs/rules.md now states one subset, and both builds refuse what leaves it at compile. `documents.jsonl` holds 25 cases of it, which Node and both Java paths run.
- **The order of fields.** Node wrote a record through an object of JavaScript, which puts a field named `1` first. It now writes canonical text from the record itself, and it reads JSON in order. Java's `RuleKernelTest` now compares JSON text as well.
- **A zero beyond an int.** Java refused a zero whose exponent lies beyond an int, such as `0E-2147483649`. It now answers zero, as docs/rules.md states. Jackson cannot carry such a fact, so no shared case reaches it. The HTTP adapters belong to slice S3.
- **Bounds of work.** A document can still demand huge intermediate values, deep nesting or templates of exponential work. stibe chose on 2026-12-24 to bound all three alike in both builds. They come with a law of their own, pre-registered before their run.
- **A second look.** A re-review found three more kinds of document that the builds read apart: a raw tab as separation, a carriage return alone as a line end, and a flow collection over several lines inside a block collection. Both builds now refuse them at compile, and `documents.jsonl` holds 31 cases. Node's reader of JSON now counts the depth of nesting when a container opens, as Jackson does.
- **Types from OpenAPI.** Node now reads the schema references as Java's `RuleTypes` does. Node runs all 2,784 lines of `cases.jsonl` and all 1,034 lines of `checks.jsonl`, so H1 leaves no library out. The reading is no algebra, so it gets no generated law. Java is its oracle: `schemas.jsonl` holds 66 hand-written cases of its edges, which Node and both Java paths run. Java read a bound only when a rule ran, and took digits other than ASCII in bounds and lengths. Both builds now refuse those texts at compile.
- **A review of the reading.** Java missed a bad pointer escape beside a line terminator, since its `.` does not match one. A long chain of `$ref` overflowed Java's stack, and schemas shared by reference took exponential time in both builds. One reference now reads at most 1,000 schemas, nested at most 50 deep, in both builds, like the bounds of BOUNDS.md for rule documents. The generated Java class writes a type out in one method, so a type of 8,189 schemas was too large for javac; 1,000 leaves room. A record of many fields also stalled javac's inference, past 11 minutes at 999 fields, so the generator now writes explicit type arguments; `s076` compiles such a record on both paths. `schemas.jsonl` holds 78 cases.
- **Pages and checkpoints.** Node now folds an ordered delivery of pages and writes and reads checkpoints as Java does. The identity of every rule in the shared files, 5,502 of them, was the same in both builds when measured once; `pages.jsonl` pins only the identities of the rules it checkpoints, and the pins of versions will pin the rest. `pages.jsonl` holds 156 cases: every partition of the collection cases, empty pages, a changed context, and 21 altered checkpoints. Java wrote their answers, checkpoint texts included, and Node and both Java paths run them. Java read a checkpoint leniently, such as a number not in lowest terms or digits other than ASCII; both builds now read only the text that the encoding writes. The review found that neither build bounded the nesting of a checkpoint, so a deep one overflowed the stack of each, at different depths. Both now refuse a checkpoint whose lists and records nest more than 1,000 levels, its own record counted; six cases more, p150 to p155, hold the bound and 100,000 levels.

### Amendment 4: the operations on dates (2027-01-01)

- **Why.** A rule could neither count the days between two dates nor tell their order. The language gained `daysBetween` and `plusDays`. No generated case was changed.
- **The cases.** `dates.jsonl` holds 55 hand-written cases: leap days, the ends of months and years, the bounds of the years, texts that are no date, and calls that the parser refuses. Python's `datetime` gave the numbers; three cases in the year 0000, which it does not know, were reckoned by hand. Node and both Java paths run them.
- **Names.** Neither name is reserved. A template of that name goes before the operation, so every document that compiled before keeps its meaning.
- **Stored dates.** A rule may store its result in a property with `format: date`, which was refused before. So the answer to `bind-b144` in `conformance/declarations` holds no problem any more.
