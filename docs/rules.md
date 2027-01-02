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
| `daysBetween(from, to)`, `plusDays(date, days)` | The days from one date to another, and the date some days after one. See [reckoning with dates](#reckoning-with-dates). |
| `templates` | A unary expression with parameter `x`. It may use the built-in operations. |
| `fold`, `seed`, `step`, `finish` | Advance an accumulator over an integer count or an ordered array. |

### Grammar

From the loosest to the tightest binding:

| Form | Notes |
| --- | --- |
| `a if test else b` | Right-associative. The test is a disjunction. |
| `a or b`, then `a and b` | Left-associative |
| `not a` | |
| `a < b`, `<=`, `>`, `>=`, `==`, `!=` | One comparison between two sums. Comparisons do not chain. |
| `a + b`, `a - b`, then `a * b`, `a / b` | Left-associative |
| `-a`, `+a` | Looser than a power, so `-2 ** 2` is -4 |
| `a ** b` | Right-associative. The exponent may carry a sign, as in `2 ** -1`. |
| `a.name` | A field of a record, repeated |
| literal, name, call, `( expression )` | |

A number literal is digits with an optional point and digits after it. It has no sign and no exponent; a fact may have both.
A text literal stands in single or double quotes. It knows the escapes `\\ \' \" \n \r \t \b \f \a \v`, `\xHH`, `\uHHHH` and `\UHHHHHHHH`, and no line break.
White space is what Java's `Character.isWhitespace` admits. Every YAML scalar is read as text, so `seed: 0` is the expression `0`.

A rule document is YAML in a subset that YAML 1.1 and 1.2 read alike. Every build refuses at compile a document that leaves it:

- A character other than line feed, carriage return and the printable ranges of SnakeYAML. A raw tab, NEL, U+2028, U+2029 and a byte order mark are refused too; the escape `\t` stays.
- A carriage return that no line feed follows.
- A backslash before a slash, anywhere in the document.
- A plain, single-quoted or double-quoted scalar over several lines. A block scalar (`|` or `>`) may span lines.
- A flow collection over several lines inside a block collection. A flow collection at the root, as in a JSON document, may span lines.
- More than 50 aliases to a collection; aliases to a text do not count.
- More than 3,145,728 code points.
- Collections nested more than 50 levels deep.

Facts are JSON. An object keeps the order of its members, so a field named `1` keeps its place. A number keeps every digit of its text.
A fact or a literal other than zero with more than 1,000 digits before or after its decimal point is invalid when it is read for an evaluation, so the fact `1E+1000` is refused.
Three bounds limit the work of one rule ([BOUNDS.md](../conformance/rules/BOUNDS.md) states them with their cases):

- Every number that an operation yields, `+ - * / **`, a sign or `round`, has at most 10,000 digits in its reduced numerator and in its denominator. A larger one is invalid when the rule runs, also when every operand is a literal, and also as an intermediate step.
- Every expression text has a depth of at most 200: a literal or a name is 1, and each operator, sign, parenthesis, field read or call adds 1 to its deepest part, so `1 + 1 + 1` is 3. A template call is one deeper than its argument and than its body, where `x` counts as deep as the argument. A deeper text is refused when the document is read.
- A template call evaluates its argument at most once, and only where its body reads `x`.

The calls `round(amount, places, MODE)`, `append(array, item)`, `daysBetween(from, to)` and `plusDays(date, days)` take their arguments in parentheses. The places of `round` are a bare digit token from 0 to 18.

The following edge cases hold in every build, and the shared cases in `conformance/rules/` check each of them:

- Signs repeat: `--6` is `-(-6)`, and `-+b` is `-(+b)`.
- The hexadecimal digits of an escape may be upper or lower case, as in `'\xe9\u20ac'`.
- The digits of the bound count as the number is written, trailing zeros included: `1.` followed by 1,001 zeros is refused, and so is `10E-1001`. A zero is exempt, whatever its exponent.
- `0 ** 0`, and `0 ** n` for a negative `n`, is invalid when the rule runs.
- `not`, `and`, `or` and the test of `if` take Booleans, and a sign takes a number; `not 1`, `1 and true`, `1 if 1 else 2` and `-true` are refused when the document is read.
- `has` and `isNull` take a field read, so `has(1)` is refused when the document is read.

Numbers remain exact until an explicit rounding call. An integer contract requires an integral value. The rule kernel uses arbitrary precision rationals.
The existing HTTP adapters still apply their own data representation and structural validation.

A guard runs before the ordered definitions. A false guard or invalid fact stops evaluation. A false predicate is a business rejection (HTTP 422).
Missing inputs, additional inputs, unknown names, incompatible branches and unsupported operations are invalid.
An input must not be named `acc` or `item`. An enumeration needs at least one label, and no label twice. Each of these is refused when the document is read.
A result whose shape differs from `returns`, such as a number for `returns: boolean`, is refused when the document is read. A result of that shape outside its bounds, such as a fraction for `integer` or a label outside an enumeration, is invalid when the rule runs.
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
A step may also read the rule's inputs. A Boolean count is refused when the document is read; any other count outside 0 to 600, or one that is not integral, is invalid when the fold runs.
For eligible array folds, `batches` consumes pages in order with fixed non-array inputs and completes the value once.
An empty array seed requires a declared array return contract to supply its element shape. A scalar final result uses a typed scalar or record seed.

Schema references resolve through the named OpenAPI documents supplied to the compiler. Weave supplies its own OpenAPI document under the name `openapi`.
The schema subset includes the shapes and constraints used by the examples. Unsupported validation keywords cause a compilation error.
A schema document is read in the YAML subset of a rule document, and only when a reference first names it. Its `openapi` must start with `3.1.`, so `3.1` alone is refused.
A reference is `name#pointer`, where the pointer is a JSON pointer with the escapes `~0` and `~1`. An array index is `0` or has no leading zero.
Inside a schema, `$ref` must be local (`#/...`) and stand alone beside annotations. A reference that leads back to itself is refused.
`type` names one kind, or a list of one kind and `null`. Each kind admits these keywords:

| Kind | Keywords |
| --- | --- |
| `integer`, `number` | `minimum`, `maximum` |
| `string` | `enum`, `minLength`, `maxLength` |
| `boolean` | none |
| `array` | `items`, which is required |
| `object` | `properties`, which is required, `required`, and `additionalProperties` as `true` or `false` |

Every kind also admits the annotations `description`, `title`, `$comment`, `example`, `examples`, `default`, `readOnly`, `writeOnly`, `deprecated` and `format`.
A bound is a decimal number with an optional sign, point and exponent, in ASCII digits only, within 1,000 digits as a fact's number. It is read when the document is compiled.
A length is ASCII digits with an optional sign, from 0 up to 2,147,483,647. A length counts code points.
One reference reads at most 1,000 schemas, nested at most 50 deep, `$ref` included; beyond that the rule is refused at compile.
`conformance/rules/schemas.jsonl` holds the shared cases of this subset.

### Reckoning with dates

A hire lasts from its first to its last day, and an invoice is due 30 days after its date.

```yaml
hired:
  inputs: { first: string, last: string, price: number }
  returns: openapi#/components/schemas/Decision
  derive:
    - days: daysBetween(first, last) + 1
  result: { allowed: days >= 1, days: days, total: days * price, due: "plusDays(last, 30)" }
```

- `daysBetween(from, to)` counts the days from the first date to the second. It is 0 for the same date and below 0 if the second lies earlier, so `daysBetween(first, last) >= 0` tests their order. The signs `<` and `>` take numbers only.
- `plusDays(date, days)` is a date again, as a text. The number of days must be integral and may be below 0.
- A date is a text in the form `2027-03-01`, a day of the calendar with a year from 0000 to 9999. Give the property `format: date`, so that the contract refuses anything else before the rule runs. Any other text, such as a date with a time, and a result beyond these years are invalid when the rule runs.
- No clock and no time zone takes part, and a rule cannot ask for today. An action can be [due by itself](store.md#actions-that-are-due-by-themselves) some days after a date.
- A template of one of these names goes before the operation, so a document from before 0.2.6 keeps its meaning.

A rule may [store](#binding-and-storing-the-result) a date in a read-only property with `format: date`.
[`dates.jsonl`](../conformance/rules/dates.jsonl) holds the shared cases.

## Binding the rule to a write

A write hook selects a named rule with `rule` or a named composition with `composition`. It may use the result as a verdict or map its values to stored fields.
Each binding supplies exactly the declared argument names. The supported points are `usecase.beforeCreate`, `usecase.beforeUpdate` and [`usecase.before<Action>`](#a-rule-before-an-action).

| Source | Meaning |
| --- | --- |
| `proposed.<property>` | A required writable field of the validated proposal, which may be a list or an object. |
| `stored.<property>` | A required readable field from the existing row identified by the request. Only a rule before an update or an action, with CRUD and SQL delegates, may use this source. |
| `input.<property>` | A required input of an action whose request body is required. Only a rule before this action may use it. |
| `context.<name>` | A fixed scalar fact declared in the top-level `context` map in Weave. |
| `referenced.<reference>.<property>` | A required readable field of the item that a [reference](store.md#references-between-resources) names. See [asking other items](#a-rule-that-asks-other-items). |
| `{first: [proposed.price, stored.price], else: 0}` | The first of these sources that has a value, otherwise the fixed one. See [a value that may be missing](#a-value-that-may-be-missing). |
| `{count: /path, where: {…}}` | How many items of a resource fit. |
| `{sum: property, of: /path, where: {…}}` | What a number of the items that fit adds up to, 0 if none fits. |
| `{jsonLogic: document.json, inputs: {code: proposed.code}}` | A named rule input computed by an explicit JsonLogic provider over checked scalar sources. |

Each field must be non-null, unless [something stands in for it](#a-value-that-may-be-missing), and supply values within the rule's declared input contract, including any enumeration and value bounds.
For a list or an object this holds down to the last field: what the rule needs must be required, of a type that fits, and within its bounds. If the rule names all fields, the contract must not allow others.
The start decides this from `type`, `properties`, `required`, `additionalProperties`, `items`, `enum` and the bounds. It refuses what it cannot decide, such as `allOf` or `const` alone, although a value might fit. A limit beside a `$ref` counts inside a list or an object, and not beside the `$ref` of the property itself.
What a rule reads of the stored item has to be there. A `readOnly` property needs a rule that stores it on creation, or an action that sets it on every way to the states in which the rule is asked. The start does not check this if handwritten hooks could fill it.
It compares the contract of the item. If a message can create the item and its payload allows more, a value that the rule does not take fails the message.
A number that a rule has stored may be longer than one that a rule can read. If another rule reads it, give the numbers of the request a `maximum`.
Context values are checked against the contract at load time. They are fixed for each loaded release.
Invalid rules or bindings stop the application or generation. Request schema errors return HTTP 400 before the rule runs.

A binding may declare independent startup examples with `checks`. Each example supplies the proposed facts, or the input of an action, and, where needed, the stored facts, the expected `allowed` verdict and the expected `outputs`.
The expected outputs of an approved example cover every mapped property. A refusal has no outputs.
Both runtime startup and code generation execute the same checked binding against these examples. The examples do not record operational decision evidence.
The [binding example tests](../java/spring-examples/src/test/java/cloud/debraighter/hexagon/examples/BindingExamplesTest.java) catch a type-correct swap of previous duration with proposed duration, and a change in the output mapping.

### A value that follows from a list

The total of an order follows from its lines, so nobody should enter it. The contract declares it `readOnly`, and a rule adds it up.

```yaml
total:
  inputs: { lines: "openapi#/components/schemas/Lines" }
  returns: number
  fold: lines
  seed: 0
  step: acc + item.quantity * item.unitPrice
```

```yaml
hooks: { usecase.beforeCreate: total, usecase.beforeUpdate: total }
ruleBindings:
  total:
    rule: total
    inputs: { lines: proposed.lines }
    store: { total: $ }
```

The schemas that a rule can refer to know no limit such as `minItems`. A contract that limits its list names the form of the list a second time without the limit, here as `Lines`, with the same schema for an entry.

### A value that may be missing

The other sources have to be there in every call. Where a value may be missing, say what stands in for it. So the amount of an entry is right, although the worker who writes it does not [see the price](store.md#properties-that-not-everybody-sees):

```yaml
/entries:
  references: { service: /services }
  seen: { price: LEAD, amount: LEAD }
  ruleBindings:
    amount:
      rule: amount
      inputs:
        hours: proposed.hours
        price: { first: [proposed.price, referenced.service.price], else: 0 }
      store: { amount: $ }
```

- **Order:** The rule takes the first source that has a value. A missing one and `null` count as none; `0`, `false` and an empty text are values. `else` is required, so the rule always gets a value.
- **Sources:** One to nine of `proposed`, `stored`, `input` and `referenced`, at the points where each of them may stand alone. At most one is a `referenced`. It is asked only if no source before it has a value, and not if the reference itself is missing. One that names no item is 422 as always.
- **Contract:** The properties and inputs need not be `required` and may be `null`, and nothing has to fill a `readOnly` one. Their type and bounds must fit the rule, and so must the value of `else`.
- **An update:** What a person does not see keeps its value, so `proposed` holds the stored one then. If somebody who sees it leaves it out, it is empty, and the next source counts.
- **Examples:** `checks` leave out what is missing. What the reference answers stands under `others` by the name of the input, such as `others: { price: 80 }`.

The readable Spring code refuses such an input; the slim application knows it.

### A rule before an action

An action has its state, and sometimes a condition beside it: whoever declines a large claim has to give a good reason.

```yaml
actions:
  decline: { from: open, to: declined, set: { note: reason } }
hooks: { usecase.beforeDecline: wellFounded }
ruleBindings:
  wellFounded:
    rule: wellFounded
    inputs: { amount: stored.amount, reason: input.reason }
    refusal: { property: reason, message: A claim of 1000 or more needs a reason of 20 characters }
```

The rule comes last. Who may not do it hears 403, a wrong form is 400, a missing version 428, an unknown item 404, an old version 412, and a state that does not allow the action 409. Only then the rule answers 422.
It judges the stored item, and the write takes place only if this item is still the same. So nobody can change the amount between the decision and the write.
Where an action sets a property that a rule reads as `stored`, the start judges the input of that action too: it may allow only what the rule takes. This holds for each action that can come before the rule. An action counts as filling a property only if no client can write the state, so with a `PUT` the state must be read-only.
An action proposes no item, so `proposed` does not exist there, and the rule only decides: `store` is refused. What the action keeps stands under its `set`.
A binding stands either before actions or before a creation and an update, because their inputs differ. Two bindings may name the same rule.
A handwritten hook at `usecase.before<Action>` runs earlier, before the item is loaded.

### A rule that asks other items

A room is booked by one person at a time, and nobody can withdraw more than there is. Such a rule needs to know what else is stored.

```yaml
/bookings:
  driven: sql
  references: { room: /rooms }
  hooks: { usecase.beforeCreate: fits, usecase.beforeUpdate: fits }
  ruleBindings:
    fits:
      rule: fits
      inputs:
        seats: referenced.room.seats
        persons: proposed.persons
        others:
          count: /bookings
          where: { room: proposed.room, from: { below: proposed.to }, to: { above: proposed.from } }
      refusal: { message: The room is too small or taken }
```

```yaml
fits:
  inputs: { seats: integer, persons: integer, others: integer }
  returns: boolean
  result: persons <= seats and others == 0
```

- **Conditions:** Each stands at a property of the asked items and names a source: `proposed`, `stored`, `input` or `context`. A source alone means equal; `is`, `below`, `above`, `atMost` and `atLeast` compare, several at once if needed. All conditions have to hold. Texts compare by the codes of their letters, so dates and times of one form stand in their order. An item without the property does not fit.
- **The item itself:** A rule that asks its own resource never counts the item of the call. An update is judged as if the item were not there yet.
- **References:** `referenced` follows the reference of the proposal, and before an action the one of the stored item. If it names nothing, the answer is 422, as for any [reference](store.md#references-between-resources).
- **At the same time:** Writes to these resources wait for one another. If an answer is no longer the same when the item is written, nothing is stored and the caller hears 409. So of two persons who book the same hour at once, one gets it.
- **Examples:** `checks` give what the other items answer under `others`, by the name of the input, such as `others: { seats: 4, others: 0 }`.

The rule is asked when its own item is written, and not when another one changes: a room that shrinks later keeps its bookings.
All resources stand in the same file and use the driven adapter `sql`, and the one with the rule uses the default use cases. Otherwise the application does not start. A sum or a count reads all items that fit at each write, so an index on the columns of the conditions helps a large table.
The readable Spring code refuses such rules; the slim application knows them.

### What a person hears

Without `refusal`, a rule that says no answers with its name, at every value that it reads from the caller. With it, the answer is the sentence, at the one property that the person should look at.
Leave out `property` if the refusal is about no single one. The property must be one that the caller can write: a writable property of the item, or an input of the action.

## Binding and storing the result

The result binding has three optional entries.

| Entry | Meaning |
| --- | --- |
| `allow` | A required non-null Boolean result path. False rejects the write with HTTP 422. |
| `refusal` | What a person hears instead of the name of the rule, see [below](#what-a-person-hears). |
| `store` | A map of managed OpenAPI properties to required non-null scalar result paths. The path `$` selects the result itself. |

A binding with neither `allow` nor `store` uses its Boolean result as the verdict, as in the shop. A binding with `store` alone may store any valid result.
Select nested record fields with dotted paths. The rule or composition runs once. After approval, the binding validates all mapped values before passing them to storage.
The target must be a read-only scalar property other than the ID or an action state. Required managed fields must be initialized by the create binding when creation is offered.
Managed fields not assigned by an update retain their previous values. Incoming managed properties are ignored.
Integer results must fit the stored integer range. Number results must have an exact terminating decimal representation within the default SQL precision and scale limit of 100,000.
The target's supported OpenAPI constraints, including enumeration, bounds and text length, apply before the write. Unsupported target constraints stop loading.
Declared result enumerations must fit the target enumeration. An unrestricted string is checked against the target at evaluation time.
A text with `format: date` takes only a [date](#reckoning-with-dates). A target with another format of a text is refused when the application starts.
Extension keywords on managed scalar schemas must be supported by the rule contract.
An invalid calculated output is an evaluation error (HTTP 500).

The [renewal Weave](../example/renewal/weave.yaml) registers existing agreements at their original limit and binds the composed renewal decision to an update.
The operation comes from Weave. The prior duration and price cap come from storage. The proposed agreement supplies the remaining application facts.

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
        rule: registerAgreementResult
        inputs: {months: proposed.months, listCents: proposed.listCents, signed: proposed.signed}
        allow: allowed
        store:
          agreedNetCents: netCents
          priceCapCents: netCents
          discountPct: discountPct
          decision: decision
          activated: activate
      activateRenewal:
        composition: protectedRenewal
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
          previousCapCents: stored.priceCapCents
        allow: allowed
        store:
          agreedNetCents: assessment.quote.netCents
          priceCapCents: assessment.quote.netCents
          discountPct: assessment.quote.discountPct
          decision: assessment.instructions.decision
          activated: assessment.instructions.activate
```

The composed assessment uses the term, credit, discount, price, margin and route rules. Acceptance, a signature and the stored price cap permit the write.
Review or decline returns HTTP 422. The demonstration supplies credit and pricing facts through the request contract.

For an update involving stored inputs or managed outputs, SQL reads the authoritative row and a private revision together. A missing row returns HTTP 404.
The conditional write saves the approved terms, managed outputs and fresh revision in one SQL statement. A competing write or a change to approved inputs or managed outputs returns HTTP 409.
Both Java paths preserve the same stored facts for that evaluation. Existing rows without a revision acquire one on their next approved write.
The revision column is private to SQL. Each writer of that table must use the same protocol. A second Weave resource may not alias a revision-protected table.
The snapshot read accesses storage directly. A revision-bound resource must not declare driven read hooks.
The CRUD and SQL delegates are required for managed outputs. Store hooks may transform unrelated fields.
The use case retains its assigned identity and restores managed values after a handwritten before-hook. Changes to these values after approval cause HTTP 409.

With a 10% discount both bindings below save an agreed net price of 9000 cents and approve the same contract.
The one changed mapping controls the price cap read by the next renewal.

| `store.priceCapCents` | Saved cap | Next quote at 10000 cents |
| --- | ---: | --- |
| `assessment.quote.netCents` | 9000 | Reject |
| `previousCapCents` | 10000 | Accept |

The [HTTP tests](../java/spring-examples/src/test/java/cloud/debraighter/hexagon/examples/RenewalBindingTest.java) run the same example using standalone, Slim and Readable.
They change the discount, context and output mapping. They verify registration and renewal, subsequent decisions, rejected and invalid outputs, and competing changes to terms or managed fields.
Schema migrations of existing business fields use the application's migrations. The SQL adapters initialize the private revision column when needed.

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
The `protectedRenewal` rule consumes that record and the separate price-cap check. It returns the approval verdict and the values the storage binding uses.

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

The edges of linking are fixed as follows, and `conformance/rules/compositions.jsonl` and `composition-types.jsonl` hold each:

- A composition document is a mapping of one composition at least. Each definition holds exactly `root`, a text, and `inputs`, a list of texts. Names of compositions and facts follow the grammar of names. The document is read in the YAML subset of a rule document.
- One composition that does not link refuses the whole document.
- A listed fact must not share its name with any rule of the library. A fact listed twice is refused, and so are two rules that read one fact as two types.
- Two rules that the root reaches must not have names that differ in case alone, such as `a` and `A`. Facts and compositions are not judged by case.
- A result links to an input only when both types are equal in every member: the fields of a record in any order, the labels of an enumeration in their order, `minimum` and `maximum` as written, so `0` and `0.0` differ, and `required`, `nullable`, open records, `minLength` and `maxLength`. An array whose schema holds more than `type` and `items` cannot be read page by page, so it differs from a plain one.
- A rule that the root does not reach neither links nor runs. Every rule that it reaches runs, even where the root's conditional does not read its result.
- A missing fact, a fact more, a result given as a fact and a fact of another type are refused when the composition runs.
- One composition reaches at most 1,000 rules. A larger graph is refused when it is linked, so neither the linker nor the generated class meets the limits of its stack or of javac.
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

The composition API executes decisions and generates independent Java code. Weave may bind its verdict and scalar managed outputs to a write.

## Select and retain a rule version

The [versioned renewal example](../example/versioned-renewal/weave.yaml) selects a named predicate from a closed enumeration in the rule library.
The `pins` document identifies the accepted immutable predicate definitions. Keep the trusted predecessor pins and add a new name and pin for a new predicate.
`VersionedRules.fingerprints` calculates candidate fingerprints. Startup checks each trusted pin against the actual predicate and rejects a selector that names an unpinned version.
A release pipeline may call `VersionedRules.load(rules, pins, schemas, predecessorPins)` with independently retained pins to enforce continuity across releases.
The scalar predicate hashes match the original exploration. A schema reference also pins the resolved type contract.

The fingerprint and the release are defined exactly, so every build gives the same pins ([VERSIONS.md](../conformance/rules/VERSIONS.md) §3):

- A rule's data is read as a rule document is read: every scalar stays its text, aliases are expanded. A fingerprint hashes that text, not its meaning, so an added space, `'é'` against `'\xe9'`, or `0` against `0.0` give another pin.
- The data is written as canonical JSON: texts in double quotes, with `\"`, `\\`, `\b`, `\f`, `\n`, `\r` and `\t`, and every other UTF-16 code unit below U+0020 or above U+007E as `\u` and four lowercase hex digits; lists in order; members sorted by the code points of their names; no white space. The fingerprint is the SHA-256 of its UTF-8 bytes in lowercase hex.
- An input or a `returns` whose text holds `#` is a reference. A rule with a reference is hashed as `{"rule": ..., "contracts": ...}` with the resolved contract of each reference. A contract keeps `minimum` and `maximum` as their text, reads `minLength` and `maxLength` as integers, sorts `required` by UTF-16 code units and keeps the order of an enumeration. An array is streamable only when its schema holds `type` and `items` alone.
- The release is the SHA-256 of the canonical JSON of `{"rules", "pins", "schemas"}`: the rule document, the verified pins and every schema document by name, as data. The source fingerprint is that of the rule document.
- A load reads every `schema:` document in the YAML subset, referenced or not, and so does `fingerprints`. Only a referenced schema must be OpenAPI 3.1. A load judges no selector; a selector is judged when a run asks for it.
- A pin document that names a rule twice is refused. A pinned rule that no selector offers is accepted. A predecessor pin is compared as exact text, and one whose rule the successor lacks or holds unpinned is refused.
- `fingerprints` answers each rule that returns a Boolean that is not nullable, and refuses the document when one rule does not compile.
- A selector of one label is accepted. A selector cannot offer another selector, which cannot be pinned. Two versions, or a version and its selector, whose names differ in case alone are refused, since the generated path writes one class for each.
- The versions' inputs are compared as types are compared for a composition, their order aside. A run's `facts` follow the selector's inputs, then those of the enumeration's first label.

```yaml
openapi: openapi.yaml
rules: rules.yaml
pins: pins.json
archive: archive
context:
  day: 200
  operation: Amend
  protection: Term
resources:
  /contracts:
    hooks:
      usecase.beforeCreate: newTerm
      usecase.beforeUpdate: reviseTerm
    ruleBindings:
      newTerm:
        selector: newAgreement
        inputs: {day: context.day, months: proposed.months, pause: proposed.pause}
        allow: allowed
        store: {agreedVersion: version, lastRelease: release, lastEvidence: evidence}
      reviseTerm:
        selector: existingAgreement
        inputs:
          day: context.day
          operation: context.operation
          protection: context.protection
          agreedVersion: stored.agreedVersion
          previousMonths: stored.months
          previousPause: stored.pause
          months: proposed.months
          pause: proposed.pause
        allow: allowed
        store: {agreedVersion: version, lastRelease: release, lastEvidence: evidence}
```

The selector returns a member of its declared version enumeration. Each candidate predicate must accept the same proposal contract.
Shared selector inputs must match exactly. Only the selected predicate executes.
The versioned result contains `version`, `allowed`, `release` and the checked `facts`. The same output mapping stores the business version and the release identifier with the terms.
Map `agreedVersion: facts.agreedVersion` to retain the previous version after a new approval.

| Effective day | Version | Calculation |
| --- | --- | --- |
| 0–99 | V1 | Active months at most 60 |
| 100–199 | V2 | Active months at most 48 |
| 200 onward | V3 | Active and pause months together at most 48 |

Term protection retains a previous version for unchanged duration terms. Agreement protection retains it for amendments. Renewal uses the current version.
These applicability choices are expressed in the selector YAML. The context is fixed per loaded release.
Both runtime and independent generated code select the same pinned version and produce the same result.

The optional `archive` directory records successful policy evaluations including business refusals. It contains immutable content-addressed release documents and exact decision evidence.
Each entry retains the selected version, checked facts, input descriptions, verdict selector and output mapping. The archive captures evaluation evidence before the conditional business write.
An archived binding also exposes `evidence`, the identifier of that record. The saved row can identify its exact decision as well as the policy release.
Its private revision remains a separate concurrency precondition.
The runtime resolves an archive path relative to Weave. The generated application resolves its default path relative to its project working directory.
The system property `hexagon.archive.dir` may redirect both to another directory. Set it in deployment when launching generated code from another working directory or when generating across filesystem roots.

```java
var archive = new DecisionArchive(Path.of("archive"));
for (String id : archive.decisions()) {
    var replay = VersionedReplay.replay(archive, id);
    System.out.println(replay.result());
}
```

Replay verifies the content addresses, recompiles the archived sources with their original pins, and compares the exact result.
Use the evidence identifier from the business record. A caller may also supply independently trusted release IDs to `replay(archive, id, trustedReleases)`.
The archive relies on externally retained identifiers and filesystem access controls for authenticity.
After installing the Java modules, list and replay evidence using `VersionedReplay` as an executable entry point.

```sh
cd java
mvn -q exec:java -pl core -Dexec.skip=false \
  -Dexec.mainClass=cloud.debraighter.hexagon.rules.VersionedReplay \
  -Dexec.args="../example/versioned-renewal/archive"
```

Append a saved evidence identifier to the argument to reproduce that decision. Optional trailing release identifiers constrain replay to those releases.
The [versioned HTTP tests](../java/spring-examples/src/test/java/cloud/debraighter/hexagon/examples/VersionedRenewalTest.java) retain the original V2 acceptance and replay it after a calendar correction selects V3 for the same facts.
The archive requires a compatible runtime. Application migrations supply newly required historical business facts.

### Edge cases of the archive

Java and Node answer these alike. The shared cases in `conformance/rules/archive.jsonl` check each one, and [ARCHIVE.md](../conformance/rules/ARCHIVE.md) §2 states the format of the files.
stibe confirmed C1 to C8 on 2026-12-24 (21:59 Zurich time), as the recommended choice "as Java, with two alignments".

- **C1.** A record refuses evidence that a read would refuse before it writes anything, such as a null mapping, a description that is no text or values nested too deep.
- **C2.** A read refuses an `allow` that is neither a text nor null, by its name.
- **C3.** A changed file fails closed. Every later record of that release or evidence refuses, and nothing repairs the file.
- **C4.** A record without `allow` replays as allowed and reads every store path.
- **C5.** The documents, input descriptions and store paths are mappings without order.
- **C6.** A store path that reads null refuses the replay.
- **C7.** An empty set of trusted releases refuses every replay. Without a set, the release is not checked.
- **C8.** Listing the decisions reads no file, so a changed file is still listed.

## Explicit JsonLogic

Declare a JsonLogic document as the source of one argument to a rule or composition. The provider supplies a typed scalar to the existing expression language.

```yaml
manual:
  jsonLogic: manual.json
  inputs: {code: proposed.title}
```

Its sources are `proposed`, `stored` and `context`. It cannot read the `input` of an action.

In the [renewal example](../example/renewal/manual.json), the provider tests whether the application code starts with `MAN-`.
Use the `manualRenewal` composition and add the above source to the `activateRenewal` inputs. Its verdict retains the ordinary decision and sends otherwise accepted manual requests to review.
Both execution paths validate the declared provider sources and result. A provider evaluation error stops the decision.
The [JsonLogic Java library](https://github.com/jamsesso/json-logic-java) 1.1.0 executes the explicitly selected formula with its own JavaScript-style arithmetic. Inputs and results must cross the checked scalar boundary. Floating-point calculations retain the result of the external library, including binary rounding effects.
Unsafe integers and non-finite or non-round-tripping decimals are rejected at that boundary. The pure operator set is checked at load time.
The generated application adds the library and Gson dependency when it uses the provider.
Node runs the same formulas by a port of its own that answers as this library does, with no dependency. `conformance/rules/jsonlogic.jsonl` holds their shared cases.

### Edge cases of the library

The library defines the answer at each place below. [JSONLOGIC.md](../conformance/rules/JSONLOGIC.md) §3.2 states each with its examples, Q1 to Q20.

- A document is strict JSON as Gson reads it, nested at most 255 levels. A raw control character in a text is accepted. A number's scale must fit an `int`.
- Every failure of the library during a run refuses the decision alike, such as `cat` of `null`, or `substr` with an index past the end or, with a length, before the start. A list or a mapping as result is refused.
- Numbers are doubles. `==` tells `0` from `-0`, and `===` does not. A text becomes a number by Java's `Double.parseDouble`, and a number becomes text by `Double.toString`, such as `1.0E7`.
- An operator that evaluates its arguments first takes the items of its one list argument. `-`, `/` and `%` use two arguments, and comparisons with three compare "between".
- An empty list is false and a mapping is true. `and` and `or` answer the deciding operand. A text equals a Boolean by its truth, and two other false values are equal.
- `var` evaluates its default first, reads a number key as Java's `int` cast, splits a path at each dot and answers the whole mapping for an empty key.
- `missing` counts a fact of `null` as present. `substr` counts UTF-16 code units, and its end is an `int` sum that wraps.
- A literal `-0` stays −0, while a fact `-0` binds as +0.

## Resume a chunked calculation

An eligible ordered array fold may consume one complete delivery or a sequence of chunks. The rule retains exact inputs and accumulator values.
The interpreted plan and generated class both expose `advance(checkpoint, page)` and `finishCheckpoint(checkpoint)`.
A null checkpoint begins a run. The successor checkpoint carries the exact accumulator, fixed context and rule identity. A changed rule or fixed context fails the next step.
A checkpoint is base64 of tagged bytes: a version byte 1, then null, false, true, a number as numerator and denominator in decimal text, a text in UTF-16 code units, a list, or a record with its members sorted by code units. Counts and lengths are 32-bit big-endian.
The rule identity is the sha256, in hex, of that encoding of the compiled rule. Node and Java write the same checkpoint for the same rule and pages, and either may resume the other's.
A checkpoint is read only in the exact text that this encoding writes: lenient base64, a number outside lowest terms or in other digits, and members out of order are refused. So is a checkpoint whose lists and records nest more than 1,000 levels, its own record counted.
`conformance/rules/pages.jsonl` holds the shared cases of pages and checkpoints.

```java
String checkpoint = rule.advance(null, firstPage);
checkpoint = rule.advance(checkpoint, secondPage);
Object result = rule.finishCheckpoint(checkpoint);
```

The [chunk example](../example/chunks/weave.yaml) uses a registered batch use case. A shared `ChunkWorker` accepts the chosen fold, a source port and a durable checkpoint port.
The H2 adapters `VersionedChunkSource` and `SqlChunkCheckpoint` commit independently. The source pins a versioned ordered view and returns an opaque continuation.
An outstanding delivery can be retried unchanged. The worker saves its exact checkpoint and successor before requesting that successor.
The successor request acknowledges the previous delivery. After storing the final result, the worker acknowledges the last delivery explicitly.
The source retains historical versions needed by active readers and may collect a retired version after every relevant cursor passes it.
Cancellation releases a reader's retention obligation.

The [chunk tests](../java/spring-examples/src/test/java/cloud/debraighter/hexagon/examples/ChunkExecutionTest.java) run the same woven use case with interpreted or independently generated folds.
They interrupt source delivery, worker commit and final acknowledgement, recover using two file-backed databases, and process overlapping runs across data changes.
The source port is independent of the rule and uses price and ID for stable ordering. The worker consumes opaque tokens and the final signal.
The batch use case is registered through the existing Weave extension point. The generated fold can be embedded in that same worker.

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
