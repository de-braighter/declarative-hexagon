# Business rules

OpenAPI describes an item's data. Weave names the points in the application flow. A rule document defines the business decision at those points.

The shop uses the following [rule](../example/shop/rules.yaml).

```yaml
limitDuration:
  inputs: {months: integer}
  guard: months > 0
  returns: boolean
  result: months <= 60
```

The [weave file](../example/shop/weave.yaml) names the document and binds the rule to both writes.

```yaml
openapi: openapi.yaml
rules: rules.yaml
resources:
  /contracts:
    hooks:
      usecase.beforeCreate: limitDuration
      usecase.beforeUpdate: limitDuration
    ruleBindings:
      limitDuration:
        rule: limitDuration
        inputs: {months: proposed.months}
```

All paths are relative to the weave file. The key under `ruleBindings` is the hook name. The `rule` selects a named definition.
Several hooks on the same resource may use a binding. A resource may supply a different binding for the same rule.
When a hook name matches a rule in the library, it needs an explicit binding. Choose distinct names for handwritten hooks.

## Language

Each named definition has `inputs`, an optional `guard`, optional ordered `derive` definitions and an optional `returns` contract.
The body is a scalar expression, a record of expressions, or a fold with an optional `finish` expression.

| Form | Meaning |
| --- | --- |
| `integer`, `number`, `boolean`, `string`, string enumeration | Types for named input facts and results |
| `schemaName#/pointer` | Refer to a supported OpenAPI schema, including arrays, objects and optional or nullable fields. |
| `+`, `-`, `*`, `/`, `**` | Exact rational arithmetic. Integral powers range from -600 through 600. |
| `<`, `<=`, `>`, `>=`, `==`, `!=` | Ordered numeric comparison and scalar equality |
| `if ... else ...`, `and`, `or`, `not` | Boolean expressions with lazy branches |
| `round(amount, places, HALF_UP)` or `HALF_EVEN` | Round explicitly to 0 through 18 decimal places. |
| `item.field`, `has(item.field)`, `isNull(item.field)` | Read a declared property, test presence, or test an explicit null. |
| `utf16Length(text)`, `append(array, item)` | Text length in UTF-16 units and appending an array element |
| `templates` | A unary expression with parameter `x`. It may use the built-in operations. |
| `fold`, `seed`, `step`, `finish` | Advance an accumulator over an integer count or an ordered array. |

Numbers remain exact until an explicit rounding call. An integer contract requires an integral value. The rule kernel uses arbitrary precision rationals.
The existing HTTP adapters still apply their own data representation and structural validation.

A guard runs before the ordered definitions. A false guard or invalid fact stops evaluation. A false predicate is a business rejection (HTTP 422).
Missing inputs, additional inputs, unknown names, incompatible branches and unsupported operations are invalid.
A field read fails for absent or null fields. Use a lazy condition to guard a read.

For example, this rule computes a sum and rounds it only after all items have been processed.

```yaml
subtotal:
  inputs:
    articles: openapi#/components/responses/Articles/content/application~1json/schema
  fold: articles
  seed: 0
  step: acc + item.price
  finish: round(acc, 2, HALF_UP)
```

Each step has the accumulator `acc` and, for an array, the current `item`.
Numeric folds admit counts from 0 through 600. A step preserves the accumulator shape. The final expression sees only `acc`.
For eligible array folds, `batches` consumes pages in order with fixed non-array inputs and completes the value once.
An empty array seed requires a declared array return contract to supply its element shape. A scalar final result uses a typed scalar or record seed.

Schema references resolve through the named OpenAPI documents supplied to the compiler. Weave supplies its own OpenAPI document under the name `openapi`.
The schema subset includes the shapes and constraints used by the examples. Unsupported validation keywords cause a compilation error.

## Binding the rule to a write

A write hook selects a named rule with `rule` or a named composition with `composition`. The selected result must be Boolean.
Each binding supplies exactly the declared argument names. The supported points are `usecase.beforeCreate` and `usecase.beforeUpdate`.

| Source | Meaning |
| --- | --- |
| `proposed.<property>` | A required writable scalar field of the validated proposal. |
| `stored.<property>` | A required readable scalar field from the existing row identified by the request. Only before-update with CRUD and SQL delegates may use this source. |
| `context.<name>` | A fixed scalar fact declared in the top-level `context` map in Weave. |

Each field must be non-null and supply values within the rule's declared input contract, including any enumeration and value bounds.
Context values are checked against the contract at load time. They are fixed for each loaded release.
Invalid rules or bindings stop the application or generation. Request schema errors return HTTP 400 before the rule runs.

The [renewal Weave](../example/renewal/weave.yaml) registers existing agreements at their original limit and binds a composed activation decision to an update.
The operation comes from Weave. The prior duration comes from storage. The proposed agreement supplies the remaining application facts.

```yaml
compositions: compositions.yaml
context:
  operation: Renew
resources:
  /contracts:
    hooks:
      usecase.beforeCreate: registerAgreement
      usecase.beforeUpdate: activateRenewal
    ruleBindings:
      registerAgreement:
        rule: registerTerm
        inputs: {months: proposed.months}
      activateRenewal:
        composition: activation
        inputs:
          operation: context.operation
          previousMonths: stored.months
          months: proposed.months
          score: proposed.score
          overdueDays: proposed.overdueDays
          years: proposed.years
          listCents: proposed.listCents
          costCents: proposed.costCents
          signed: proposed.signed
```

The composed activation uses the term, credit, discount, price, margin and route rules. Acceptance and a signature permit the write.
Review or decline returns HTTP 422. The demonstration supplies credit and pricing facts through the request contract.

Before evaluating a stored-fact rule, SQL reads the authoritative row and a private revision together. A missing row returns HTTP 404.
The conditional write checks that revision and assigns a new one. A competing write or a change to approved proposal inputs returns HTTP 409.
Both Java paths preserve the same stored facts for that evaluation. Existing rows without a revision acquire one on their next approved write.
The revision column is private to SQL. Each writer of that table must use the same protocol. A second Weave resource may not alias a revision-protected table.
The snapshot read accesses storage directly. A revision-bound resource must not declare driven read hooks.
Driven update hooks may transform unrelated fields. Changing an approved input after the rule ran stops the write with HTTP 409.

The [HTTP tests](../java/spring-examples/src/test/java/cloud/debraighter/hexagon/examples/RenewalBindingTest.java) run the same example using standalone, Slim and Readable.
They change the discount from 10 to 15 and 20 percent, then switch the context to amendment. They check migration, rejected writes and a competing database writer.

## Execution

The shared compiler resolves the rule, checks its contracts and builds a typed expression model.
Standalone and Slim evaluate that model before the write. Readable generates a Java method from the model and calls it before the write.
The generated project has no dependency on a Hexagon artifact. It contains the same JDK-only value semantics as the interpreter.

Every compiled rule is also directly callable. A consumer supplies the named facts and receives the calculated value, whether scalar, record or array.

```java
var rules = RuleCompiler.compile(Path.of("rules.yaml"));
Object result = rules.get("limitDuration").run(Map.of("months", 60));

RuleSource.write(rules.get("limitDuration"), "example.rules", "DurationRule", Path.of("src/generated/java"));
```

`RuleCompiler` and `Kernel` are in `cloud.debraighter.hexagon.rules`. `RuleSource` is in `cloud.debraighter.hexagon.generator`.
The generated class exposes `run(Map<String, ?>)` and, for an eligible collection fold, `batches(Iterable<? extends Map<String, ?>>)`.
It compiles with JDK 21 alone. Numeric results are reduced rational values. `Rational.decimalExact()` converts a terminating result to BigDecimal.

## Compose complete rules

A composition links each input of a rule to an external fact or to the result of another named rule. The expression language stays the same.
The [renewal example](../example/renewal/rules.yaml) contains complete rules for term protection, credit, discount, price, margin and the final decision.
The [composition document](../example/renewal/compositions.yaml) names the desired result and the trusted facts needed from the caller.

```yaml
offer:
  root: boundQuote
  inputs: [operation, previousMonths, months, score, overdueDays, years, listCents, costCents]
renewal:
  root: combinedRenewal
  inputs: [operation, previousMonths, months, score, overdueDays, years, listCents, costCents, signed]
```

The `boundQuote` rule receives the calculated discount, price and decision. The `instructions` rule uses the same decision for activation and approval.
Both return records declared in the [renewal OpenAPI schema](../example/renewal/openapi.yaml).
The `combinedRenewal` rule receives these two results and returns one record with both.

```mermaid
flowchart LR
    termAllowed --> route
    creditOK --> discountPct --> netCents --> marginPct --> route
    creditOK --> route
    discountPct --> boundQuote
    netCents --> boundQuote
    route --> boundQuote
    route --> activation --> instructions
    route --> reviewAmount --> instructions
    route --> instructions
    netCents --> reviewAmount
    boundQuote --> combinedRenewal
    instructions --> combinedRenewal
```

Compile the library and link the compositions to it before execution.

```java
var rules = RuleCompiler.compile(Path.of("example/renewal/rules.yaml"),
    Map.of("openapi", Path.of("example/renewal/openapi.yaml")));
var compositions = RuleComposition.compile(Path.of("example/renewal/compositions.yaml"), rules);
Object result = compositions.get("renewal").run(facts);

CompositionSource.write(compositions.get("renewal"),
    "example.renewal", "RenewalDecision", Path.of("src/generated/java"));
```

`RuleComposition` is in `cloud.debraighter.hexagon.rules`. `CompositionSource` is in `cloud.debraighter.hexagon.generator`.
The generated class exposes `run(Map<String, ?>)`. It invokes the independently generated rule classes directly.

Every internal dependency must declare its return contract. The input contract of its consumer must match that declaration exactly, including constraints.
The linker rejects missing, ambiguous, circular and unused inputs. External fact names and rule names occupy a single namespace within each composition.
The caller supplies exactly the declared external facts. The linker provides intermediate results and executes each reachable rule once per request.
Every rule performs its input, guard and result checks. A new request recalculates all values.
Several composed results in the same generated package share their rule classes. Different rule releases use separate packages or source roots.

For the same renewal application, a change in the discount rule affects both offer and instructions.
The [composition tests](../java/spring-examples/src/test/java/cloud/debraighter/hexagon/examples/RuleCompositionTest.java) exercise 720 scenarios across three discount policies.

| Discount | Net amount | Margin | Decision |
| ---: | ---: | ---: | --- |
| 10% | 90.00 | 16.67% | Accept |
| 15% | 85.00 | 11.76% | Review |
| 20% | 80.00 | 6.25% | Decline |

The tests also tighten a constituent guard and attempt to supply a fabricated intermediate result. Both execution paths reject these inputs.

The composition API executes decisions and generates independent Java code. A composition with a Boolean result can also be bound to a Weave write hook.
Policy version selection, storing arbitrary rule outputs and delivery recovery remain separate work.
An explicit JsonLogic provider is also outside this implementation.

## Check all three

From the repository root run the Java verification suite.

```sh
mvn -f java/pom.xml verify
```

The three shop suites check 60 and 61 months on both create and update. They verify 400 for zero and preserve stored contracts on rejections.
The [rule kernel test](../java/spring-examples/src/test/java/cloud/debraighter/hexagon/examples/RuleKernelTest.java) compiles the exploration examples and their generated Java counterparts.
It compiles generated rules on an empty application classpath and runs them with a JDK-only parent class loader.
To replay a changed policy in a separate checkout, set the result in the shop rule document to `months <= 48`, then run the same suites with an independent expected limit.

```sh
mvn -f java/pom.xml test -Dshop.test.limit=48 "-Dtest=ShopContractTest,SpringReadableTest,SpringSlimTest" -Dsurefire.failIfNoSpecifiedTests=false
```

Spring Readable regenerates during the Maven build. Standalone and Slim read the changed document at startup.
