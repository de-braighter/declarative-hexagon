# Declarative Hexagon

**Declarative ports, adapters and executable business rules**

Write what is the same once, declare where it applies, and program only the difference.

The [website](https://de-braighter.github.io/declarative-hexagon/) explains the idea without code.

Declarative Hexagon reuses the same application flow across resources. A **driving adapter** calls a **use case**, which calls a **driven adapter**. The Java implementation provides REST, messaging, CRUD, actions, SQL storage and a contract-derived web interface. Applications can register their own parts.

Describe a resource and its operations, choose the reusable parts, and express the business differences.

| Declaration | What it describes |
| :--- | :--- |
| OpenAPI and AsyncAPI | Data, operations, requests, responses and events |
| `weave.yaml` | Delegates, hooks, actions, message routing, and the binding of business rules |
| `rules.yaml` and compositions | Typed business decisions, calculations and dependencies between rules |
| Optional `ui.yaml` | The titles, fields, list columns, action labels and resource references of the contract-derived page |

The [concept](docs/concept.md) explains the shared architecture. The [measured comparison](docs/concept.md#the-proof-in-numbers) covers the original example applications.

## Two execution approaches

The same declarations can drive an application at runtime or generate readable Java code.

| Application | Execution |
| :--- | :--- |
| Standalone | The Java runtime loads and checks the declarations and executes the shared parts. |
| Spring Slim | A generated starter application uses the same runtime and aspects. |
| Spring Readable | A generator emits controllers, services, repositories and rule methods. The generated application has no Hexagon dependency. |

The runtime and generator use the same checked rule model. A YAML policy change takes effect on restart in the runtime variants and after regeneration and rebuilding in Readable. See [Spring Boot](docs/spring.md).

## Project guide

| Where | What |
| :--- | :--- |
| [`docs/concept.md`](docs/concept.md), [`docs/patterns.md`](docs/patterns.md) | The idea, the numbers, and the patterns beyond CRUD |
| [`docs/rules.md`](docs/rules.md) | Business rule authoring, composition, bindings, versioning, replay, JsonLogic and chunk processing |
| [`docs/ui.md`](docs/ui.md), [`schema/ui.schema.json`](schema/ui.schema.json) | The default web interface and its optional UI configuration |
| [`schema/weave.schema.json`](schema/weave.schema.json) | The form of the weave file as JSON Schema, for editors and for every language |
| [`java`](java) | The skeleton, one module per aspect, see [below](#take-only-what-you-need). [`RestDelegate`](java/rest/src/main/java/cloud/debraighter/hexagon/rest/RestDelegate.java) and [`MessageDelegate`](java/messages/src/main/java/cloud/debraighter/hexagon/messages/MessageDelegate.java) are adapters, [`CrudDelegate`](java/crud/src/main/java/cloud/debraighter/hexagon/crud/CrudDelegate.java) and [`ApprovalDelegate`](java/approval/src/main/java/cloud/debraighter/hexagon/approval/ApprovalDelegate.java) hold the use cases, [`SqlStoreDelegate`](java/sql/src/main/java/cloud/debraighter/hexagon/sql/SqlStoreDelegate.java) the store |
| [`example/shop`](example/shop) | CRUD with search, a YAML duration rule, actions with input and a replaced driven adapter |
| [`example/renewal`](example/renewal) | Contract renewal with composed rules, managed outputs and a conditional write |
| [`example/versioned-renewal`](example/versioned-renewal) | Pinned policy versions, term and agreement protection, durable decision evidence |
| [`example/chunks`](example/chunks) | Restartable exact array folds over a stable paged source |
| [`example/library`](example/library), [`example/desk`](example/desk) | Actions with states, and messages between two applications |
| [`example/masterdata`](example/masterdata) | A catalog and three systems that keep a copy, without a line of code |
| [`java/.../conventional`](java/examples/src/main/java/cloud/debraighter/conventional) | Library, desk and master data once more, written the usual way, for the comparison |
| [`site`](site) | The website, one page without a build step, published from `main` |
| [`docs/spring.md`](docs/spring.md) | The same declarations as a Spring Boot application, as readable code or on top of a starter |
| [`ContractSuite`](java/examples/src/test/java/cloud/debraighter/hexagon/examples/ContractSuite.java) | The test skeleton: derives the tests from the contracts and runs against every build |

The examples use plain OpenAPI and, where messages are involved, AsyncAPI. Each has a `weave.yaml` for its bindings. Rule libraries and compositions accompany the examples that use them.

## Try it

You need Java 21 and Maven.

```bash
cd java
mvn verify
mvn compile exec:java -pl examples -am
```

```bash
curl -i localhost:8080/customers --json '{"name": "Ada"}'
curl -i localhost:8080/contracts --json '{"title": "Support", "months": 60}'
curl -i localhost:8080/contracts --json '{"title": "Support", "months": 61}'
```

The shop also serves a [web interface](docs/ui.md) at [http://localhost:8080/ui/](http://localhost:8080/ui/).

The UI validation tests expect English diagnostic messages. On a JVM with another default language, use `mvn '-DargLine=-Duser.language=en -Duser.country=US' verify` for the test run.

## Add a resource

1. Add paths and schema to `example/shop/openapi.yaml`, with two `examples` for the tests.
2. Add one line to `example/shop/weave.yaml`: `/suppliers: {}`

Interface, use cases, table and tests are there.

The shop selects REST, shared CRUD and SQL as its defaults in [weave.yaml](example/shop/weave.yaml).

```yaml
openapi: openapi.yaml
rules: rules.yaml
delegates:
  driving: rest
  usecase: crud
  driven: sql
resources:
  /customers: {}
```

The empty mapping uses those defaults. A different resource can select a particular implementation, such as `driven: fixedCurrencies` for currencies.

## Business rules in YAML

Can a contract run for 61 months? The shop declares its duration policy in [rules.yaml](example/shop/rules.yaml).

```yaml
limitDuration:
  inputs: {months: integer}
  guard: months > 0
  returns: boolean
  result: months <= 60
```

Weave connects that rule to both writes. The binding obtains the duration from the validated proposal.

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

This is an excerpt of the [shop Weave](example/shop/weave.yaml). The named hook points to the binding, which selects the rule and supplies its facts.

The shared [shop tests](java/examples/src/test/java/cloud/debraighter/hexagon/examples/ShopSuite.java) exercise both writes in all three application variants. A 60-month contract passes and 61 months returns HTTP 422.
Zero months violates the request schema and returns HTTP 400. Both refusals preserve existing stored contracts.

The shop specifies that both write hooks are required. The standalone and Slim shops check them before serving requests, and the Spring example build checks them before generating Readable.

### What a rule can express

The [business rules guide](docs/rules.md) describes the language and how to run the examples.
It supports exact rational arithmetic, explicit rounding, lazy branches, typed scalar and record results, bounded repetition and ordered collection folds.
Rule inputs can reference supported OpenAPI schemas, including arrays, objects and optional or nullable fields.

| Capability | Example |
| :--- | :--- |
| **Bind inputs and verdicts.** Read proposed scalar fields, stored scalar facts on supported updates and fixed context. Use independent `checks` to assert the intended verdict and outputs at startup or generation. | [Shop](example/shop), [binding checks](docs/rules.md#binding-the-rule-to-a-write) |
| **Compose complete rules.** Reuse named calculations and their contracts. The compiler checks dependencies and rejects cycles. The execution plan runs each reachable rule once per request. | [Renewal](example/renewal), [composition](docs/rules.md#compose-complete-rules) |
| **Persist managed results.** Use `allow` for approval and `store` to map checked scalar results to read-only OpenAPI properties. | [Renewal](example/renewal), [result binding](docs/rules.md#binding-and-storing-the-result) |
| **Choose a pinned version.** Protect unchanged terms or an existing agreement, and apply the current predicate on renewal. Save the chosen agreement version through the result binding. | [Versioned renewal](example/versioned-renewal), [version selection](docs/rules.md#select-and-retain-a-rule-version) |
| **Replay a decision.** For pinned version-selector bindings, an optional archive retains the release documents, checked facts, result and mappings. Replay checks the original exact result. | [Versioned renewal](example/versioned-renewal), [replay](docs/rules.md#select-and-retain-a-rule-version) |
| **Use JsonLogic explicitly.** Declare a JsonLogic document as a typed input to a rule or composition. The provider uses its own arithmetic semantics and an evaluation error stops the decision. | [Manual renewal](example/renewal/manual.json), [provider binding](docs/rules.md#explicit-jsonlogic) |
| **Resume a fold.** A registered batch use case uses a shared worker with interpreted or generated folds. A stable source and durable exact checkpoint support recovery after independent commits. | [Chunks](example/chunks), [chunk processing](docs/rules.md#resume-a-chunked-calculation) |

The [kernel tests](java/spring-examples/src/test/java/cloud/debraighter/hexagon/examples/RuleKernelTest.java) compare interpreted and generated code with 2,784 exploration cases and 92 collection partitions.
The [composition tests](java/spring-examples/src/test/java/cloud/debraighter/hexagon/examples/RuleCompositionTest.java) exercise eight renewal consumers over 720 scenarios.
The [fixture inventory](java/spring-examples/src/test/resources/rule-examples/README.md) describes the selected cases and their reference results.


## Search

The search follows from the parameters of the list operation in `openapi.yaml`. Their names are enough, no extension is needed:

| Parameter | Meaning |
| :--- | :--- |
| the name of a property, such as `available` | only items with exactly this value |
| `q` | text in any string property, ignoring case |
| `sort` | the order; the contract lists the allowed values as `enum`, a leading `-` means descending |
| `limit`, `offset` | paging, with `default` and `maximum` from the contract |

If the contract declares the header `X-Total-Count`, the response carries the total number of items.

```bash
curl 'localhost:8080/articles?q=pen&maxPrice=5&sort=-price&limit=10'
```

For special queries, every part has a hook before the search: `driving.beforeList`, `usecase.beforeList` and `driven.beforeList`. They can change the parameters. In addition, `driven.query` contributes its own SQL conditions. In the example `maxPrice` is not a property, so the hook `priceLimit` turns it into an SQL condition. If such a hook is missing, the application reports it at start.

## Hooks

Every part handles every call in the same way: **before, apply, after**. `apply` is the work of the part, and `before` and `after` are hooks that do nothing by default. For three parts (`driving`, `usecase`, `driven`) and five CRUD operations, that makes a matrix of 30 points. The name always follows the same pattern, such as `usecase.beforeCreate` or `driving.afterList`.

All parts and all hooks work on the same structure, the [`Call<I, O>`](java/core/src/main/java/cloud/debraighter/hexagon/Call.java). It carries the input through the hexagon and the output back. Generics give every operation its types:

| Operation | Input `I` | Output `O` |
| :--- | :--- | :--- |
| `List` | `Query`, the search parameters | `Page`, the items and their total |
| `Create` | the item | the item as created |
| `Read` | the id | the item |
| `Update` | the item with its id | the item as updated |
| `Delete` | the id | the item that was deleted |

A hook can call handwritten Java or refer to a declared [business rule](#business-rules-in-yaml). Handwritten hooks read and change the typed call, or throw a `Problem` to end it.

A rejected request answers `application/problem+json`. Its optional `errors` list names affected properties and messages. A rule refusal identifies the proposal properties that the rule reads.

Because the flow is the same everywhere, hooks also work on a part that was replaced by a class of your own. Think of it as the lifecycle of a hexagon: a call enters through the driving adapter, passes the use case and the driven adapter, reaches the store and returns the same way.

Actions also use the lifecycle.

![The hooks in the lifecycle of a hexagon: for list, read, create, update and delete, from the driving adapter through the use case and the driven adapter to the store and back](docs/lifecycle.svg)

## Take only what you need

Every aspect is a module of its own. It knows the core and no other aspect, so each one can be used alone, and all of them together:

| Module | What it adds |
| :--- | :--- |
| [`core`](java/core) | The call, lifecycle, declarations, rule compiler and runtime, composition and chunk worker |
| [`rest`](java/rest) | Driving adapter: REST |
| [`messages`](java/messages) | Driving and driven adapter: receive and send messages |
| [`crud`](java/crud) | Use cases: list, create, read, update, delete |
| [`approval`](java/approval) | Use cases: actions that change the state of an item |
| [`sql`](java/sql) | Driven adapter: SQL storage, conditional writes and H2 chunk source and checkpoint adapters |
| [`ui`](java/ui) | Web interface derived from the contracts and Weave |
| [`start`](java/start) | All of them together |

```java
new Registry(MessageDelegate.aspect(broker))                  // only messages
    .useCase("own", (resource, driven) -> new MyUseCase(resource));

new Registry(RestDelegate.aspect(), CrudDelegate.aspect())    // REST and CRUD on a store of your own
    .driven("own", resource -> new MyStore(resource));
```

An application that only receives messages needs no OpenAPI contract: its items have the form of the messages. What the weave file uses but nobody has registered is reported at start. [`AspectsTest`](java/examples/src/test/java/cloud/debraighter/hexagon/examples/AspectsTest.java) runs every aspect without the others.

## Spring Boot

Generate either a **Readable** or a **Slim** Spring Boot application from the same declarations. The [Spring guide](docs/spring.md#generate-an-application) gives the Maven commands and describes the generated projects, custom hooks, adapters and current limits. The build exercises the shared tests against both forms.

## Beyond CRUD

CRUD is only the first case. [Beyond CRUD](docs/patterns.md) describes the next two patterns: an action on an existing item, and events.

The [library](example/library) uses all three: books and members, loans that are approved and returned, and events in plain AsyncAPI. Its [weave file](example/library/weave.yaml) has 18 lines, and [`Library`](java/examples/src/main/java/cloud/debraighter/hexagon/library/Library.java) holds the one business rule. The [desk](example/desk) is its counterpart: it receives what the library sends and answers it, and its AsyncAPI file points to the channels of the library instead of describing them again. [Master data](example/masterdata) travels from a catalog to three systems that keep a copy. Desk, catalog and receivers have no code of their own. [`Start`](java/start/src/main/java/cloud/debraighter/hexagon/start/Start.java) runs their weave files with the default registered parts.

Actions can declare request bodies in OpenAPI and map their values to read-only properties in Weave. The shop's claim example uses `decline: { from: open, to: declined, set: { note: reason } }`.
SQL updates an action only if the item remains in the state that was read. A competing transition returns HTTP 409. See [actions](docs/patterns.md#an-action-on-an-existing-item).

Because the contract is plain OpenAPI, a test generator works out of the box:

```sh
(cd java && mvn compile exec:java -pl examples -am -Dexec.mainClass=cloud.debraighter.hexagon.library.Library) &
pip install schemathesis
schemathesis run example/library/openapi.yaml --url http://localhost:8080 --checks all
```

It reports one finding, the business rule: a loan of more than 28 days is valid for the contract and rejected by the rule.

## Check declarations before startup

`Weaver.check(weaveFile, registry)` reports declaration problems before building any part. Full weaving validates the resources and registered checks before creating stores or subscribing to messages.
With the Java modules installed, check an example that uses only the default registry:

```bash
cd java
mvn -q exec:java -pl start -Dexec.skip=false \
  -Dexec.mainClass=cloud.debraighter.hexagon.start.Start \
  -Dexec.args="--check ../example/masterdata/catalog/weave.yaml"
```

The command exits with 1 if the declarations contain a problem. Application-specific hooks and parts require the application's own registry. Constructor failures, including SQL name checks, may still occur when a part is built.

## A page from the contract

The [UI module](java/ui) reads the HTTP resources, operations and fields from the contracts and the action states from Weave. It serves a web interface at `/ui/`.
Lists use the declared search parameters, with paging when the contract declares `limit` and `offset`. Forms show fields, offer allowed actions and display the application's property-specific errors. The server determines whether a request is valid.

The defaults work without a UI document. Set `ui: ui.yaml` in Weave to customise titles, labels, list columns and resource references. The [UI guide](docs/ui.md) includes a configuration example.
The [UI schema](schema/ui.schema.json) defines those options. Startup and check-only validation report unknown resources, fields or invalid configuration.

Standalone's default registry includes the UI. Spring Slim serves it when the module is on its classpath. Generated Slim projects include the module when Weave declares `ui:`. Readable generation reports an explicit `ui` declaration as unsupported.

An aspect can also register a [`Pages`](java/core/src/main/java/cloud/debraighter/hexagon/Pages.java) provider through `Registry.pages(...)`. Standalone and Slim serve the public files beside API resources and reject conflicting paths at startup.
The UI module sends a public view of the declared resources to the browser. Table names, column mappings, hooks and rule definitions stay on the server.
The page files receive a content security policy. The API and page responses from the shared REST endpoint carry `nosniff`. See [UI limits](docs/ui.md#limits) for supported field types and configuration.

## Limits

The implementation demonstrates the reusable patterns through tested applications. The following boundaries matter when adopting it.

- The default CRUD and SQL mapping supports flat scalar properties. The rule kernel supports the documented OpenAPI subset for structured facts and results. Unsupported rule-schema constraints stop compilation.
- The SQL adapters and generated SQL are tested with H2. The default applications use an in-memory H2 DataSource, so their stored data is lost on process restart. Durable storage requires application database configuration. The independent chunk source and checkpoint tests use file-backed H2 databases.
- For SQL-backed updates whose rule uses stored facts or managed outputs, a private row revision protects the approved values. Supported actions check the previous state. A competing change within the protected interval returns HTTP 409. Ordinary updates and deletes without a concurrency precondition use the item ID alone. The provided CRUD adapters have no client-version check or general transaction spanning multiple statements.
- Managed outputs require the supported CRUD and SQL write paths. Context values are fixed for a loaded release. The application supplies historical data migrations. A release pipeline may check continuity against independently retained predecessor pins.
- Decision archives retain evaluated pinned version-selector decisions. Replay relies on retained evidence identifiers and compatible interpreter behaviour. Archive access and trusted release identifiers belong to the deployment.
- Chunk processing supports eligible ordered array folds with a registered batch use case, a shared worker and the demonstrated H2 adapters. Source retention for abandoned runs and additional database adapters remain open.
- The default message broker runs in-process. An application can supply a real broker. Failed message receivers record the failure, and automatic retry remains outside that adapter's scope.
- The standalone server listens on loopback and accepts local host names only. Standalone and Slim reject browser writes from a foreign origin and enforce the supported JSON request body. Default Standalone and Slim applications provide no authentication or sign-in. Anyone who can reach the API or UI may invoke the available operations. Readable code omits the origin check. Its application must supply sign-in and origin protection through Spring Security.
- The default UI supports scalar input forms and reference choices. Nested objects and arrays can be displayed, and custom layouts remain application work. See [UI limits](docs/ui.md#limits).
- The two Spring forms have distinct request-validation and extension boundaries. See [Spring limits](docs/spring.md#limits).

## Contributing

Contributions are welcome, including implementations in other languages. [CONTRIBUTING.md](CONTRIBUTING.md) says how it works, [GOVERNANCE.md](GOVERNANCE.md) who decides. Please report security problems [privately](SECURITY.md).

## License

[Apache License 2.0](LICENSE)
