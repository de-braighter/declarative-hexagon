# Shared cases of the rules

Both builds of the rule kernel read this folder: Java's [`RuleKernelTest`](../../java/spring-examples/src/test/java/cloud/debraighter/hexagon/examples/RuleKernelTest.java), and the Node.js test of `node/rules` once it lands. [LAWS.md](LAWS.md) states the laws both builds keep, how generated cases are made, and when a run fails.

| File | One line holds |
| --- | --- |
| `cases.jsonl` | `library`, `rule`, `label`, `facts` and the `expected` value of the exploration |
| `checks.jsonl` | the same, or `invalid: evaluate` in place of `expected`, for arithmetic, bounds, rounding, contracts and limits |
| `invalid.jsonl` | a rule `document` as text, its `label`, and `invalid: compile` |
| `documents.jsonl` | hand-written documents at the edges of the subset of YAML, in the form of `generated.jsonl`; a `pad` writes out `times` copies of `text` in place of `@pad@` |
| `dates.jsonl` | hand-written cases of `daysBetween` and `plusDays`, in the form of `generated.jsonl`; the calendar of Python answered them |
| `generated.jsonl` | 5,000 cases of [LAWS.md](LAWS.md), each with its `id`, `law`, `label`, rule `document`, `facts` and `expected` or `invalid` at a stage. `generator/generate.py` writes it; it is frozen by Amendment 1 and must not be edited by hand |
| `schemas.jsonl` | hand-written cases of the OpenAPI subset that a rule reads: a rule `document`, its OpenAPI documents by name under `schemas`, `facts`, and `expected` or `invalid` at a stage |
| `pages.jsonl` | calls of a fold over pages: `batches` of `pages`, `advance` from a `checkpoint` by a `page`, and `finish` of a checkpoint, each with its `expected` value or checkpoint text, or `invalid`. A line names a `library` of this folder or carries its own `document` |
| `compositions.jsonl` | the generated cases of [COMPOSITIONS.md](COMPOSITIONS.md): a rule document as `rules`, a composition document as `compositions`, the `composition` to run, its `facts`, and the oracle's `expected` value or `invalid` stage |
| `composition-types.jsonl` | the type equality of a link, case by case, with its `schemas`; Java's interpreter wrote the answers |
| `composition-renewal.jsonl` | each composition of the renewal example on each renewal fact, with a `library` and Java's interpreter's answer |
| `bounds.jsonl` | the cases of [BOUNDS.md](BOUNDS.md): numbers at 10,000 digits, expressions at depth 200, templates that evaluate their argument once. `generator/bounds.py` writes it; it is frozen by the first amendment of BOUNDS.md and must not be edited by hand |
| `versions.jsonl` | the generated cases of [VERSIONS.md](VERSIONS.md): a `call` of `fingerprints`, `load` or `run` on `documents` by name (`rules`, `pins`, `schema:<name>`), with a `selector` and `facts` for a run, and the oracle's `expected` value or `invalid` stage. `generator/versions.py` writes it; it is frozen by Amendment 1 and must not be edited by hand |
| `version-contracts.jsonl` | the cases of law V3 and of the example, in the same form; the generator writes them unanswered, and Java's interpreter answers them by `WriteVersionAnswers`, which must run after every run of the generator |
| `version-findings.jsonl` | the cases of finding F6, VERSIONS.md Amendment 3: documents that `fingerprints` refuses; `generator/version_findings.py` writes them |
| `jsonlogic.jsonl` | the cases of the JsonLogic provider of [JSONLOGIC.md](JSONLOGIC.md): a `document`, `inputs` and `returns` by type, `facts` as JSON text, and the `expected` value or `invalid` stage. `generator/jsonlogic.py` writes it, and Java's provider answers it by `WriteJsonLogicAnswers`, which must run after every run of the generator; it is frozen by Amendment 1 and must not be edited by hand |

The cases were taken from the Java build at commit `fdb2adc`. A value is written as in `cases.jsonl`. `invalid` names the stage where a rule fails: `compile` when its document is read, `evaluate` when it runs on its facts. Java names the reason by a message only, so the stage is compared. `RuleKernelTest` also requires the interpreter and the generated class to give the same message; it no longer pins a message's words, such as `left:` for a fact outside its enumeration.

## The exploration

These rule documents come from the YAML language exploration. They exercise the same syntax without translation into Java-specific rule declarations.
The test generates each named rule as Java and compares it with the interpreter on the same input.

`cases.jsonl` records 2784 inputs and expected outputs from the exact exploration interpreter.

| Library | Cases |
| --- | ---: |
| Scalar and shipping | 230 |
| Credit, eight rounding policies | 1672 |
| Renewal, three discount rates | 720 |
| Version selectors and predicates | 134 |
| Collections | 28 |

The credit data derives from [DMN TCK 0087](https://github.com/dmn-tck/tck/tree/83608b156ec261462f55d9826ea11bc44f3d9c7d/TestCases/compliance-level-3/0087-chapter-11-example).
The reference run checked the nine expected values per policy against the original XML and varied income over 201 values.
The reference run also checked the shipping permission matrix and the independent collection expectations.
The fixture is differential evidence for this language implementation. It does not establish general DMN conformance or commercial policy.

`variants.json` records the exact expression changes for the rounding and discount policies. It derives each alternative from the single base document.
Expected numbers are encoded as `{"$number":"numerator/denominator"}` or their integral equivalent. Facts remain JSON values.
The test uses that encoding to compare exact values across separate Java class loaders.

`operations.yaml` adds independent checks for rational arithmetic, bounds, rounding, lazy evaluation and strict domain and return contracts. Their facts and answers are the lines of `checks.jsonl`.
The test also replays all 92 ordered partitions of the collection data and checks empty pages.

The composition test uses the existing 720 renewal inputs and declared expected quotes.
The [renewal example](../../example/renewal) holds the shared rules, named compositions and OpenAPI return contracts.
The combined renewal uses the offer and instructions as inputs. The graph shares the calculation of the route, prices and credit check.
The protected renewal reuses the combined result and an independently calculated price-cap check.
The manual-review composition extends the protected renewal with a supplied Boolean decision input.
The generated composition test checks all eight consumers, independent Java compilation, repeated requests, changed guards and rejected graph configurations.
