# Review 1 of LAWS.md, blind

An independent reviewer, a model session that had not written LAWS.md, judged version 1 on 2026-12-24 against docs/rules.md and the Java rule kernel. It edited no file.
This is its report, shortened to its findings. Version 2 of LAWS.md takes in every required change; the last column says where.

## Required changes

| # | Change | Where in version 2 |
|---|---|---|
| 1 | L15 is false for literals: the lexer reads `[0-9]+(\.[0-9]+)?` only; exponents occur in facts alone | 3.1, L15 |
| 2 | Add a grammar and precedence table: unary minus looser than `**`, `**` right-associative, comparisons do not chain, escapes, white space | 3.1, and docs/rules.md "Grammar" |
| 3 | Bound the exponent and digits of a fact; `1E+999999999` makes Java run `10^999999999`; a time limit per case; a timeout is a difference | 3.3, finding F1 |
| 4 | Pair every invalid case with a control that gives a value; compare a reason later | 1, 4, 6 |
| 5 | L16 cannot be tested while answers compare as maps: compare ordered canonical JSON text | 1, 5, L16 |
| 6 | Freeze `generate.py` and the sha256 of `generated.jsonl` before either build runs | 4 |
| 7 | List the cases left out for OpenAPI now, not by count at run time | 2 |
| 8 | Name both Java paths, the interpreter and the generated code | 1, 5 |
| 9 | Run every case and report all differences; a Java difference blocks the merge instead of stopping the run | 5 |
| 10 | Let docs/rules.md decide a dispute between oracle and Java, by an amendment a person confirms | 5 |
| 11 | Set a minimum per law and per outcome, and report the share of invalid answers | 4, 5 |
| 12 | Make L11 precise on `1.0` and `1E+3`, L13 on the reach of the label check and unused templates, L14 on `minLength` counting code points | L11, L13, L14 |
| 13 | Bound `**` in generated trees, so the run measures semantics, not memory | 4 |

## Laws found ambiguous or incomplete

- L4: `**` is right-associative, `x ** -n` parses, a literal exponent out of range fails at evaluate, `2.0` is integral.
- L5: `p` must be a bare digit token, so `018` is 18 and `1+1`, `2.0`, `-1` fail at compile.
- L6: `==` needs one shape and a scalar; text against number is a compile error; comparisons do not chain.
- L10: lists have no length limit, a count of `3.0` is accepted, the step cannot see the folded list, an empty list as seed needs a list as return type.
- L13: templates are parsed only where called; the label check reaches only a direct literal operand.
- L14: `utf16Length` counts code units, `minLength` code points.

## Where JavaScript is likely to differ

`JSON.parse` loses digits and turns `-0` into a float; JavaScript's `\s` differs from `Character.isWhitespace` on U+00A0, U+FEFF and U+001C to U+001F; `BigInt("0x10")` accepts forms the language refuses; a YAML reader of 1.2 types `seed: 0` unless every scalar stays text; a huge exponent throws in BigInt and hangs in Java.

## Optional improvements taken in

Fact forms `-0`, `1e3`, `1E-0`; ties of negatives at every `p`; escape literals with lone surrogates; NBSP and U+001F in expressions; each tree printed with the fewest and with full parentheses; template scope; a list fold beyond 600 items is already in `checks.jsonl`.
