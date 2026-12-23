# Executable rule examples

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

`operations.yaml` adds independent checks for rational arithmetic, bounds, rounding, lazy evaluation and strict domain and return contracts.
The test also replays all 92 ordered partitions of the collection data and checks empty pages.

The composition test uses the existing 720 renewal inputs and declared expected quotes.
The [renewal example](../../../../../../example/renewal) holds the shared rules, named compositions and OpenAPI return contracts.
The combined renewal uses the offer and instructions as inputs. The graph shares the calculation of the route, prices and credit check.
The protected renewal reuses the combined result and an independently calculated price-cap check.
The manual-review composition extends the protected renewal with a supplied Boolean decision input.
The generated composition test checks all eight consumers, independent Java compilation, repeated requests, changed guards and rejected graph configurations.
