# Declarative Hexagon

**Declarative ports and adapters**

Write what is the same once, declare where it applies, and program only the difference.

The [website](https://de-braighter.github.io/declarative-hexagon/) explains the idea without code.

**New here? [Start here](docs/overview.md)** builds a first application in a few minutes, and says where a change belongs.

The idea is explained in the [concept](docs/concept.md), with the [measured comparison](docs/concept.md#the-proof-in-numbers) against the usual way of writing the same applications. It uses the three parts of ports and adapters: a **driving adapter** calls a **use case**, and the use case calls a **driven adapter**. The technology is a choice: here the driving adapters speak REST and messages, and the driven adapter keeps the data in an SQL store. It could just as well be a NoSQL store.

What an application is made of stands in a few files, each with one matter:

| File | What it says |
| :--- | :--- |
| `openapi.yaml`, `asyncapi.yaml` | The data and its limits, the calls, the messages, and who may do what. Plain OpenAPI and AsyncAPI, without extensions |
| `weave.yaml` | Which part serves a resource, and what is special about it: hooks, actions, messages, and which rule runs where |
| `rules.yaml` | [Business rules](#business-rules): decisions and calculations that need no code |
| `ui.yaml`, `documents.yaml` | Only what should look different on the [page](docs/ui.md) and in the [documents](docs/documents.md) |

The same files run in four ways:

| Way | What it is |
| :--- | :--- |
| [Java](java) | The runtime reads the files at the start, checks them and serves the application |
| [Node.js](node) | The same in TypeScript. Both builds answer the same [shared cases](conformance) |
| [Spring Boot, slim](docs/spring.md#slim-application) | An application of your own on a starter that runs the same Java parts |
| [Spring Boot, readable](docs/spring.md#readable-code) | A generator writes controllers, services, repositories and the rules as Java code, which no longer depends on this project |

A changed file takes effect at the next start, and in readable code when it is generated again.

| Where | What |
| :--- | :--- |
| [`docs/concept.md`](docs/concept.md), [`docs/patterns.md`](docs/patterns.md) | The idea, the numbers, and the patterns beyond CRUD |
| [`schema/weave.schema.json`](schema/weave.schema.json) | The form of the weave file as JSON Schema, for editors and for every language |
| [`schema/migrations.schema.json`](schema/migrations.schema.json) | The form of the file that says what has happened to the data |
| [`schema/scenarios.schema.json`](schema/scenarios.schema.json) | The form of the file that says what people do with an application |
| [`schema/view.schema.json`](schema/view.schema.json) | What the application tells a page, so that anybody can write another one |
| [`schema/openapi`](schema/openapi) | The schemas of OpenAPI 3.0 and 3.1, against which every contract is checked at the start |
| [`node`](node) | The Node.js build, growing module by module beside Java, with the same contracts and weave files |
| [`conformance`](conformance) | The cases that the Java and the Node.js build both read, once |
| [`java`](java) | The skeleton, one module per aspect, see [below](#take-only-what-you-need). [`RestDelegate`](java/rest/src/main/java/cloud/debraighter/hexagon/rest/RestDelegate.java) and [`MessageDelegate`](java/messages/src/main/java/cloud/debraighter/hexagon/messages/MessageDelegate.java) are adapters, [`CrudDelegate`](java/crud/src/main/java/cloud/debraighter/hexagon/crud/CrudDelegate.java) and [`ApprovalDelegate`](java/approval/src/main/java/cloud/debraighter/hexagon/approval/ApprovalDelegate.java) hold the use cases, [`SqlStoreDelegate`](java/sql/src/main/java/cloud/debraighter/hexagon/sql/SqlStoreDelegate.java) the store |
| [`example/shop`](example/shop) | CRUD with search, hooks and a replaced part. [`Shop`](java/examples/src/main/java/cloud/debraighter/hexagon/shop/Shop.java) holds only what is different |
| [`example/renewal`](example/renewal) | Contract renewal with composed rules, managed outputs and a conditional write |
| [`example/versioned-renewal`](example/versioned-renewal) | Pinned policy versions, term and agreement protection, durable decision evidence |
| [`example/chunks`](example/chunks) | Restartable exact array folds over a stable paged source |
| [`example/library`](example/library), [`example/desk`](example/desk) | Actions with states, and messages between two applications |
| [`example/lending`](example/lending) | The library and the desk as one application: a weave file made of weave files |
| [`example/lending-local`](example/lending-local) | The same application in one place where it runs: a weave file that fills the open places |
| [`example/pickup-point`](example/pickup-point) | A contract only, which the desk implements |
| [`example/masterdata`](example/masterdata) | A catalog and three systems that keep a copy, without a line of code |
| [`example/tasks`](example/tasks) | Protection against changes by several people at once, without a line of code |
| [`example/expenses`](example/expenses) | Three roles, and who may do what |
| [`example/orders`](example/orders) | Lines, a total that follows from them, and a rejection that needs a good reason, without a line of code |
| [`example/invoices`](example/invoices) | Documents of the items, checked against the contract at the start and served as pages of HTML and as files of Word and Excel, without a line of code |
| [`java/.../conventional`](java/examples/src/main/java/cloud/debraighter/conventional) | Library, desk and master data once more, written the usual way, for the comparison |
| [`site`](site) | The website, one page without a build step, published from `main` |
| [`docs/documents.md`](docs/documents.md) | The model of a document from a definition and an item, in Java and in Node.js, by one form and shared cases |
| [`docs/running.md`](docs/running.md) | How an application is packed and run, by any environment, and what it may rely on |
| [`docs/releasing.md`](docs/releasing.md) | How the images and the npm packages are published |
| [`schema/package.schema.json`](schema/package.schema.json) | What a packed application says of itself |
| [`docs/rules.md`](docs/rules.md) | The language of the business rules, how they are bound, composed, versioned and checked |
| [`docs/ui.md`](docs/ui.md), [`docs/scenarios.md`](docs/scenarios.md), [`docs/agents.md`](docs/agents.md) | The page from the contract, what people do with an application, and tools for agents |
| [`docs/store.md`](docs/store.md), [`docs/sign-in.md`](docs/sign-in.md) | Where the data goes, and how persons sign in |
| [`docs/spring.md`](docs/spring.md) | The same declarations as a Spring Boot application, as readable code or on top of a starter |
| [`ContractSuite`](java/examples/src/test/java/cloud/debraighter/hexagon/examples/ContractSuite.java) | The test skeleton: derives the tests from the contracts and runs against every build |

Each example is a folder with an OpenAPI contract without extensions, an AsyncAPI contract where messages are involved, and a `weave.yaml` that weaves contracts, delegates and special cases together.

## Try it

You need Java 21 and Maven.

```bash
cd java
mvn test
mvn compile exec:java -pl examples -am
```

```bash
curl localhost:8080/customers --json '{"name": "Ada"}'
curl localhost:8080/contracts --json '{"title": "Support", "months": 60}'
curl localhost:8080/contracts --json '{"title": "Support", "months": 61}'   # rejected by the business rule
```

The page of the shop is at [http://localhost:8080/ui/](http://localhost:8080/ui/).

An application without handwritten code needs only Node.js 24 and no copy of the runtime:

```bash
npx @de-braighter/hexagon-start --weave example/tasks/weave.yaml --check       # says what is wrong and starts nothing
npx @de-braighter/hexagon-start --weave example/tasks/weave.yaml --port 8080
```

The images `ghcr.io/de-braighter/hexagon-node` and `ghcr.io/de-braighter/hexagon-java` run a [packed application](docs/running.md).

## Add a resource

1. Add paths and schema to `example/shop/openapi.yaml`, with two `examples` for the tests.
2. Add one line to `example/shop/weave.yaml`: `/suppliers: {}`

Interface, use cases, table and tests are there.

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

Every part handles every call in the same way: **before, apply, after**. `apply` is the work of the part, and `before` and `after` are hooks that do nothing by default. With three parts (`driving`, `usecase`, `driven`) and five operations, that makes a full matrix of 30 points. The name always follows the same pattern, such as `usecase.beforeCreate` or `driving.afterList`.

A rule of the domain belongs into the use case. There a hook runs whoever calls: a request, an agent, or a [message](#beyond-crud) that `receive` turns into a create, an update or a delete, also where the contract offers no such call. The hooks at the store, `driven.before…` and `driven.after…`, are deprecated, because a store only keeps items. They still run, and the start names them.

All parts and all hooks work on the same structure, the [`Call<I, O>`](java/core/src/main/java/cloud/debraighter/hexagon/Call.java). It carries the input through the hexagon and the output back. Generics give every operation its types:

| Operation | Input `I` | Output `O` |
| :--- | :--- | :--- |
| `List` | `Query`, the search parameters | `Page`, the items and their total |
| `Create` | the item | the item as created |
| `Read` | the id | the item |
| `Update` | the item with its id | the item as updated |
| `Delete` | the id | the item that was deleted |

A hook is either handwritten or a [business rule](#business-rules). A handwritten hook reads and changes the call, or throws a `Problem` to end it.

A rejected request answers `application/problem+json`. Where single properties are the reason, the list `errors` names each one with its message, so that a form can show it at the right field. For a rule these are all properties of the proposal that it reads.

Because the flow is the same everywhere, hooks also work on a part that was replaced by a class of your own. Think of it as the lifecycle of a hexagon: a call enters through the driving adapter, passes the use case and the driven adapter, reaches the store and returns the same way.

The only point outside the matrix is `driven.query` for custom SQL conditions.

![The hooks in the lifecycle of a hexagon: for list, read, create, update and delete, from the driving adapter through the use case and the driven adapter to the store and back](docs/lifecycle.svg)

## Business rules

May a contract run for 61 months? The shop says so in its [rules.yaml](example/shop/rules.yaml):

```yaml
limitDuration:
  inputs: {months: integer}
  guard: months > 0
  returns: boolean
  result: months <= 60
```

The [weave file](example/shop/weave.yaml) says where the rule runs and what it reads, here before both writes:

```yaml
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

A contract for 60 months is taken, and one for 61 months is refused with 422. Zero months already break the [contract](example/shop/openapi.yaml) and get 400. The [shop tests](java/examples/src/test/java/cloud/debraighter/hexagon/examples/ShopSuite.java) ask this of every form of the shop.

The runtime and the generator use the same checked rule model, and both builds answer the same [cases](conformance/rules). Numbers are exact, without the rounding of a double. A rule can do more:

| What | Example |
| :--- | :--- |
| Give a value that nobody else may set, such as a total that follows from the lines | [Orders](example/orders), [storing the result](docs/rules.md#binding-and-storing-the-result) |
| Decide about an action, with what the caller gave and what is stored | [Orders](example/orders), [a rule before an action](docs/rules.md#a-rule-before-an-action) |
| Be put together from other rules, each of which runs once | [Renewal](example/renewal), [composition](docs/rules.md#compose-complete-rules) |
| Prove itself: `checks` name facts and the expected answer, and the start compares | [Binding](docs/rules.md#binding-the-rule-to-a-write) |
| Keep the version under which something was agreed, and replay the decision later | [Versioned renewal](example/versioned-renewal), [versions](docs/rules.md#select-and-retain-a-rule-version) |
| Read a formula in JsonLogic, with the arithmetic of that library | [Renewal](example/renewal/manual.json), [JsonLogic](docs/rules.md#explicit-jsonlogic) |
| Work through a long list in chunks and go on after an interruption | [Chunks](example/chunks), [chunks](docs/rules.md#resume-a-chunked-calculation) |

The start checks the hooks and rules that a weave file names. That a write needs a certain rule, only the application knows: the shop checks in its [code](java/examples/src/main/java/cloud/debraighter/hexagon/shop/ShopBindings.java) that both writes have `limitDuration`.

## Take only what you need

Every aspect is a module of its own. It knows the core and no other aspect, so each one can be used alone, and all of them together:

| Module | What it adds |
| :--- | :--- |
| [`core`](java/core) | The call, the flow before, apply, after, the hooks, and the reading of the declarations |
| [`rest`](java/rest) | Driving adapter: REST |
| [`messages`](java/messages) | Driving and driven adapter: receive and send messages |
| [`nats`](java/nats) | A broker outside the process, for [messages between applications](docs/running.md#messages-between-applications) |
| [`crud`](java/crud) | Use cases: list, create, read, update, delete |
| [`approval`](java/approval) | Use cases: actions that change the state of an item |
| [`sql`](java/sql) | Driven adapter: an SQL store |
| [`ui`](java/ui) | A page for every resource, made from the contract |
| [`mcp`](java/mcp) | Driving adapter: the operations as tools for [agents](docs/agents.md) |
| [`security`](java/security) | Persons who [sign in](docs/sign-in.md) at a provider of OpenID Connect. The only module that needs a library for it |
| [`start`](java/start) | All of them together |

```java
new Registry(MessageDelegate.aspect(broker))                  // only messages
    .useCase("own", (resource, driven) -> new MyUseCase(resource));

new Registry(RestDelegate.aspect(), CrudDelegate.aspect())    // REST and CRUD on a store of your own
    .driven("own", resource -> new MyStore(resource));
```

An application that only receives messages needs no OpenAPI contract: its items have the form of the messages. What the weave file uses but nobody has registered is reported at start. [`AspectsTest`](java/examples/src/test/java/cloud/debraighter/hexagon/examples/AspectsTest.java) runs every aspect without the others.

Wherever the code names a weave file, its files may also lie elsewhere than on the disk, such as in an archive or a database. They then stand behind the port `ApplicationFiles`: in Java it gives a `Path` for the weave file, and in Node.js [`hexagonOf`](node/README.md#embedding) takes it as `files`:

```java
ApplicationFiles files = ApplicationFiles.inMemory(contentsByName);
Weaver.application(files.path("weave.yaml"), registry);
```

## A page from the contract

With the module `ui`, every application has a page at `/ui/`: lists with search and paging, forms, and the actions that the state of an item allows. It needs nothing but the contract and the weave file. What should look different goes into a `ui.yaml`, and only that. See [The page](docs/ui.md).

## Tools for agents

With the option `--mcp`, an agent finds every operation of the contract as a tool, by the Model Context Protocol. It is held to the same contract, roles and rules, and needs no declaration of its own. See [Agents](docs/agents.md).

## Spring Boot

From the same declarations comes a Spring Boot application, in two forms: as **readable code** with a controller, a service and a repository for each resource and no dependency on this project, or as a **slim application** on top of a starter that sets up the aspects on the classpath. The same tests run against both. See [Spring Boot](docs/spring.md).

## Changes by several people

Two people open the same item, and the second one saves over the change of the first without knowing. The standard answer of HTTP is a tag for each version, and the contract only has to declare it:

```yaml
get:                      # answers the tag of the version
  responses: { "200": { headers: { ETag: { schema: { type: string } } }, … } }
put:                      # needs the tag that was read
  parameters: [ { name: If-Match, in: header, required: true, schema: { type: string } } ]
```

That is all. The store keeps a version for each item, and compares it in the same statement that writes. Whoever knows only an old version gets 412, and 428 if the header is missing. Deletions and actions take the header too: if one change of a resource needs it, all of them do, and a caller who really does not care sends `If-Match: *`. The page sends it by itself and offers to load the latest state. [`example/tasks`](example/tasks) shows it, without any code. The readable Spring code does not have it yet, and the generator says so.

## Who may do what

OpenAPI has a place for that too. Since version 3.1 the list in `security` may name roles:

```yaml
security: [ { signIn: [] } ]                                  # as a rule: any person who is signed in
paths:
  /expenses/{id}/approve:
    post: { security: [ { signIn: [LEAD] } ], … }             # this role
  /expenses/{id}/pay:
    post: { security: [ { signIn: [FINANCE, LEAD] } ], … }    # both roles
  /expenses:
    get: { security: [ { signIn: [STAFF] }, { signIn: [LEAD] } ], … }   # one of them
  /policies:
    get: { security: [], … }                                  # everybody
```

The application checks it before it looks at the body or the item, and answers 401 or 403. A weave file can also say [whose an item is](docs/store.md#items-of-ones-own), so that everybody sees only the own hours and a lead those of all. And it can name [properties that only some roles see](docs/store.md#properties-that-not-everybody-sees), such as a price. Every hook can ask the call who acts: `call.person()`. A contract that asks for persons does not start without a sign-in, and `security` at a place where OpenAPI ignores it is reported.

To try it, invent some persons:

```sh
Start example/expenses/weave.yaml --persons example/expenses/persons.yaml   # prints the address to open
```

The address holds a key, and whoever has it can be any of these persons. So this is for trying only, on one machine. For real persons there is the module `security`: it [signs them in](docs/sign-in.md) at any provider of OpenID Connect. Under Spring Boot, [Spring Security](docs/spring.md#who-may-do-what) knows the persons. A message carries no person, and its receiver checks no role: whoever may write to a channel is trusted.

## What must come of it

[Scenarios](docs/scenarios.md) say what people do with an application, and what must come of it. `Start` runs them without a line of code:

```yaml
An expense needs a lead:
  - { as: Sam, do: create, at: /expenses, with: { title: Train, amount: 12.5 }, name: train }
  - { as: Sam, do: approve, item: train, refused: 403 }
  - { as: Lea, do: approve, item: train, then: { status: approved } }
```

## Data that lasts

An application keeps its data in memory until the place where it runs names a [database](docs/store.md): a file, or PostgreSQL. Nothing changes in the application. When the contract changes, the tables follow, and [what only you can know](docs/store.md#when-the-contract-changes) stands in a file beside it. An item can [refer to items of other resources](docs/store.md#references-between-resources): the application checks that they are there, and keeps them as long as they are named. A rule can [ask other items](docs/rules.md#a-rule-that-asks-other-items) before a write, such as whether a room is already booked or how much is left. And an item can show [totals of others](docs/store.md#totals-of-an-item), such as what a customer still owes, and a resource can show [groups of others](docs/store.md#groups-of-items), such as the sales of each month, or the [history of another one](docs/store.md#the-history-of-an-item): who changed what, and when. Photos and receipts can lie [at an item as files](docs/store.md#files-of-an-item), in the same database. Bills and offers can get [consecutive numbers](docs/store.md#consecutive-numbers), with no gap and none twice. And an action can be [due by itself](docs/store.md#actions-that-are-due-by-themselves), such as a reminder 30 days after the bill.

```sh
DATABASE_URL=jdbc:h2:file:./data Start example/tasks/weave.yaml
```

## Beyond CRUD

CRUD is only the first case. [Beyond CRUD](docs/patterns.md) describes the next two patterns: an action on an existing item, and events.

One call can do an action with [several items](docs/store.md#an-action-with-several-items): all of them, or none. An action can take something with it. The contract describes it as the body of the request, and the weave file says where it is stored, such as the reason of a refusal in the shop: `decline: { from: open, to: declined, set: { note: reason } }`. An item that has left the state in the meantime answers 409.

The [library](example/library) uses all three: books and members, loans that are approved and returned, and events in plain AsyncAPI. Its [weave file](example/library/weave.yaml) has 18 lines, and [`Library`](java/examples/src/main/java/cloud/debraighter/hexagon/library/Library.java) holds the one business rule. The [desk](example/desk) is its counterpart: it receives what the library sends and answers it, and its AsyncAPI file points to the channels of the library instead of describing them again. [Master data](example/masterdata) travels from a catalog to three systems that keep a copy. Desk, catalog and receivers have no code of their own: [`Start`](java/start/src/main/java/cloud/debraighter/hexagon/start/Start.java) runs any weave file. With `--check` in front of the file it only says what is wrong, without opening a port or a database.

Because the contract is plain OpenAPI, a test generator works out of the box:

```sh
(cd java && mvn compile exec:java -pl examples -am -Dexec.mainClass=cloud.debraighter.hexagon.library.Library) &
pip install schemathesis
schemathesis run example/library/openapi.yaml --url http://localhost:8080 --checks all
```

It reports one finding, the business rule: a loan of more than 28 days is valid for the contract and rejected by the rule.

## Applications as parts

A weave file can be made of other weave files. The [lending example](example/lending/weave.yaml) puts the library and the desk together:

```yaml
parts:
  library: { use: ../library/weave.yaml, at: /library }
  desk: { use: ../desk/weave.yaml, at: /desk }
```

A part stays what it is and does not know that it is a part. It keeps its contracts, its code and its own store, and all parts share the messages. So the library still answers `/loans` in its own contract, and the application reaches it at `/library/loans`. Approving a loan there makes a pickup appear at `/desk/pickups`.

- `at` gives a part its place. Without it, the part keeps its paths.
- Two parts must not offer the same path, and no place may lie inside another. Both are mistakes at the start and are never settled silently.
- A part may itself be made of parts.
- Every part has a registry of its own: `Weaver.application(weaveFile, registries)` asks for it by the name of the part, such as `library`, or `lending.library` for a part of a part. [`Lending`](java/examples/src/main/java/cloud/debraighter/hexagon/lending/Lending.java) only says which part brings code.

```sh
cd java && mvn compile exec:java -pl examples -am -Dexec.mainClass=cloud.debraighter.hexagon.lending.Lending
```

An application says what it offers and what it needs. `Weaver.describe(weaveFile)` reads it from the files alone:

- the calls it answers and the messages it sends,
- the messages somebody outside must send, and those it only listens to. A received message is required exactly when what it does cannot be done by a call the application offers. The desk needs `loan.approved`, because a pickup comes into being in no other way. The library can do without `desk.book-returned`, because a loan can be returned with a call as well. `required: { loan.approved: false }` on the resource says otherwise.
- A message that one part sends and another receives is connected inside, so nobody outside has to bring it.
- what somebody has to bring before it can run: `http` for the calls, `broker` for the messages, a `store`, and `signIn` where a call asks for a person. All parts share `http`, the broker and the sign-in, and every part keeps a store of its own, so the lending example is open for `broker`, `http`, `library.store` and `desk.store`. The registry still fills these places in code. If the start fails, it names the places nobody has filled, such as `Still open: broker, desk.store`, and `Weaver.open(weaveFile, registries)` gives them at any time.

The weave file fills an open place with `set`. A place asks for a contract (`http`, `broker`, `store` or `signIn`), the catalogue names what keeps it, and the weave file chooses. No class is named:

```yaml
# example/lending-local/weave.yaml: the lending application on a developer's machine
parts:
  lending: { use: ../lending/weave.yaml }

set:
  http: rest
  broker: broker in the process
  lending.library.store: database in memory
  lending.desk.store: database in memory
```

```java
Catalogue catalogue = new Catalogue()
    .offer("database in memory", Description.STORE, part -> SqlStoreDelegate.aspect(database(part)));
Weaver.application(weaveFile, catalogue, part -> code(part));
```

An application that is started from its files needs no catalogue. The start itself, as a command or in a [package](docs/running.md), offers what it brings anyway: `rest`, `broker in the process`, `database in memory`, and [the sign-in it has](docs/sign-in.md#choosing-the-sign-in-in-the-weave-file). So `example/lending-local/weave.yaml` starts as it is, in Java and in Node.js. A part that chooses `database in memory` loses its data at the end, also where `DATABASE_URL` keeps that of the others. With `BROKER_URL` nobody can choose `broker in the process`. The start reads no file of a catalogue; that takes a Java program, as here.

The catalogue can be a file as well. A blueprint says which settings it has, and every entry around it fills some of them. So an enterprise decides what holds for everybody, and a project and the place where it runs fill the rest:

```yaml
# example/lending-local/catalogue.yaml
h2 database:               # a blueprint: the code knows how to build it
  offers: store
  slots:
    address: { type: text }
    user: { type: text, default: sa }
    password: { type: secret }

company database@2:        # what holds for every project
  use: h2 database
  fixed: { user: lending }

database in memory:        # the place where it runs fills the rest
  use: company database@2
  set:
    address: "mem:lending-{part}"
    password: { secret: LENDING_DATABASE_PASSWORD }
```

- What is `fixed` cannot be changed further out. A `default` can.
- A secret is never written down, only the name under which the place where it runs keeps it.
- An entry with a setting still open cannot be chosen, and the start says which setting.
- A name may carry a version. An entry can be `blocked` with a reason, and whoever still uses it is told at the start.
- Only a blueprint needs code: `Catalogue.read(file).blueprint("h2 database", (part, settings) -> ...)`.

The kit puts the two together. It reads what an application leaves open and what the catalogue has, and writes the weave file of a place where the application runs:

```bash
Start --kit example/lending/weave.yaml example/lending-local/catalogue.yaml /tmp/lending-here/weave.yaml
```

It sets every open place for which the catalogue has exactly one entry ready. Where there are several, none, or only entries with a setting still open, it leaves the place open, writes a comment into the file and says what is left to decide. `Kit.propose(application, folder, catalogue)` does the same in code.

So a place where the application runs is itself a weave file that wraps the application and sets what that leaves open. A place that is set is open no more: nobody further out can set it again. An offer that keeps another contract than the place asks for, a name the catalogue does not have and a place that does not exist are mistakes at the start. What no weave file sets, the registry may still fill in code.

A weave file can also be a contract only. It says what holds and has no inside, so nobody can run it, and applications implement it:

```yaml
# example/pickup-point/weave.yaml
contract: true
openapi: ../desk/openapi.yaml
```

```yaml
# example/desk/weave.yaml
implements: ../pickup-point/weave.yaml
```

A part can be asked for by its contract alone. Its name is then an open place, and a weave file further out chooses with `set` which application keeps the contract:

```yaml
parts:
  library: { use: ../library/weave.yaml, at: /library }
  point: { contract: ../pickup-point/weave.yaml, at: /point }
```

```yaml
set:
  branch.point: ../desk/weave.yaml
```

The contract says enough to see how the parts fit before anybody implements it. Whoever is chosen has to keep the contract, whether or not it says so with `implements`.

Who writes `implements` is checked before the start: the application has to offer at least the calls and messages of the contract, and may need at most the messages the contract needs or listens to. The fields are compared too: the application has to give every field the contract promises, in the same type, may not require more from a caller than the contract does, and a message of the contract has to carry what the application requires in it. Fields are compared by name, type and format, not yet by their limits such as an enum or a length.

Everything is offered unless the weave file hides it:

```yaml
hide:
  - loan.approved                        # the address of a message
  - /library/members                     # a path, with every call at and below it
  - POST /library/loans/{id}/reject      # one call
```

A hidden call answers like a path nobody has, and the page does not offer it. An entry that hides nothing is a mistake, and so is hiding a message that a part needs and nobody inside sends. What a part hides stays hidden one level up.

A hidden message travels under a name of the application's own, such as `lending.inside.loan.approved`, after the folder of the weave file that hides it. So nobody outside hears it, and nobody outside can send it.

The sign-in and the page belong to the whole application, so a person signs in once and finds everything in one menu:

- Every part hears from the one sign-in who asks, and decides by the roles of its own contract. A role has the same name in every part, as the provider gives it.
- The [page](docs/ui.md#an-application-made-of-parts) at `/ui/` shows the resources of every part. A weave file that only wraps one part leaves everything to it, so that part looks as it does without the wrapper.
- Whoever starts the application in code gives the sign-in and the pages to the registry of the whole. The registry of a part must have neither.

The generator for Spring writes one application, so each part is generated on its own.

## Limits

Before version 1, a release may change what applications rely on. Mistakes in the weave file, and the parts of a contract that this project cannot serve, are reported at the start, as far as it knows them. What to know before relying on it:

- **Data:** An item holds texts, numbers, truth values, lists and objects. Nobody can [search or sort](docs/store.md#lists-and-objects-in-an-item) by a list or an object. The data lives in memory unless the environment [names a database](docs/store.md): H2 or PostgreSQL in Java, PostgreSQL in Node.js.
- **Changes at the same time:** Protection is there where the contract declares `ETag` and `If-Match`, and always between a rule or an action and its write. Otherwise the last change wins.
- **Persons:** A role decides about an operation, never about a single item, unless the weave file says [whose an item is](docs/store.md#items-of-ones-own). Without a sign-in, whoever reaches the application may do everything that its contract leaves open.
- **Requests:** The body ends at 1 MiB unless [`MAX_REQUEST_BYTES`](docs/running.md#what-the-environment-sets) says otherwise. Only the upload of a [file](docs/store.md#files-of-an-item) may be larger.
- **Messages:** They stay in the process unless a packed application gets a [broker](docs/running.md#messages-between-applications), which is NATS. Without a lasting store, a message that cannot be handled is recorded and lost.
- **Node.js:** It runs handwritten hooks at the use case and the store, not at the driving adapter, and no `driven.query`. A rule that keeps its decisions in an archive runs in Java only.
- **Spring Boot, page, documents:** Each has [limits](docs/spring.md#limits) [of its](docs/ui.md#limits) [own](docs/documents.md#limits).

## Contributing

Contributions are welcome, including implementations in other languages. [CONTRIBUTING.md](CONTRIBUTING.md) says how it works, [GOVERNANCE.md](GOVERNANCE.md) who decides. Please report security problems [privately](SECURITY.md).

## License

[Apache License 2.0](LICENSE)
