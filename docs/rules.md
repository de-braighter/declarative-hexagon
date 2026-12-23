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

## Expressions in this implementation

The rule document maps names to definitions with `inputs`, optional `guard`, optional `returns: boolean` and required `result`.
Both expressions are comparisons of declared integer inputs or decimal integer literals within the signed 64-bit range.
The operators are `<`, `<=`, `==`, `!=`, `>=` and `>`. Inputs are required writable non-null integer fields from the proposed item.
The binding identifies each source with `proposed.<property>`. The supported hook points are `usecase.beforeCreate` and `usecase.beforeUpdate`.

Invalid rules or bindings stop the application or generation. Missing or noninteger facts and false guards cause evaluation failures.
A false result is a business rejection (HTTP 422). Request schema errors return HTTP 400 before the rule runs.

## Execution

The shared declarations compiler resolves the rule, checks its inputs and builds a typed comparison model.
Standalone and Slim evaluate that model before the write. Readable generates a Java method from the model and calls it before the write.
The generated project has no dependency on a Hexagon artifact. Its rule code uses Java integer comparisons.

The first slice covers integer predicates on proposed values. Arithmetic, folds, stored-state bindings, returning values, version selection and composition remain future slices.

## Check all three

From the repository root run the Java verification suite.

```sh
mvn -f java/pom.xml verify
```

The three shop suites check 60 and 61 months on both create and update. They verify 400 for zero and preserve stored contracts on rejections.
To replay a changed policy in a separate checkout, set the result in the shop rule document to `months <= 48`, then run the same suites with an independent expected limit.

```sh
mvn -f java/pom.xml test -Dshop.test.limit=48 "-Dtest=ShopContractTest,SpringReadableTest,SpringSlimTest" -Dsurefire.failIfNoSpecifiedTests=false
```

Spring Readable regenerates during the Maven build. Standalone and Slim read the changed document at startup.
