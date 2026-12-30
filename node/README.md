# Declarative Hexagon in Node.js

The Node.js implementation of the same idea, with the same contracts, weave files and cases as [Java](../java).
It grows module by module; the plan names the order. Today it holds the frame; `core`, which reads a weave file and its contracts as Java does, through the port `ApplicationFiles` and without Node.js; `files`, which fills this port from the disk; `schemas`, which judges a value against a schema; `rules`; `chunks`, which folds a source page by page with a rule and keeps a checkpoint after each step, as Java's chunk worker does; `documents`, with `documents-office` and `documents-html`, which write its model as files of Word and Excel and as a static page; `flow`, which carries a call through CRUD and the actions of a resource to a store, and asks a rule before a write; `rest`, which speaks HTTP as Java does; `ui`, which draws the view of a page from the declarations and `ui.yaml` and reads a folder of another page, as Java does; `messages`, which receives and sends the messages of the AsyncAPI contract through a broker; `nats`, which takes these messages to other applications; `sql`, which keeps the data in PostgreSQL in the tables that Java makes; `security`, which signs persons in at a provider of OpenID Connect, by the authorization code flow with PKCE, as Java's OpenIdSignIn does, with `jose` for the tokens; and `start`, which serves the resources of a weave file and of the files it is made of, each part at its place with its own store and the handwritten hooks of its own module, given as `--code <part>=<module>`. The whole application serves its page under `/ui/`, the own page of [`ui/`](../ui/) or the folder of `--page <folder>`, with `person.json` for whoever asks, as in Java. An operation that the contract closes to a role answers 401 without a person and 403 without the role, as in Java, and the invented persons of `--persons <file>` sign in by the key that the start prints, or persons sign in at the provider that `SIGN_IN_ISSUER`, `SIGN_IN_CLIENT`, `SIGN_IN_SECRET`, `SIGN_IN_ROLES` and `SIGN_IN_ADDRESS` name, and the programs that `SIGN_IN_PROGRAMS` admits act in their own name, with `DATABASE_URL` set, as in Java; a hook gets the person in the call. With PostgreSQL each part keeps its tables in a schema of its own, as in Java. A hook runs before and after the work of the use case and of the store, in the order Java runs it; a hook of the driving adapter and the query hook are refused at the start. A rule runs where a hook names it before a create, an update or an action. It may read the stored item and give values of the item, which nobody else may set: `flow` keeps what a rule has approved, and a write that a hook has changed since is refused with 409, as in Java. A rule that records its decisions in an archive is refused at the start.

You need Node.js 24.

```bash
cd node
npm ci
npm run check   # types, format and lint
npm test
node start/src/main.ts --weave ../example/masterdata/catalog/weave.yaml --port 8080
# --broker stdio joins the broker of a test that started the process, see conformance/messages
# DATABASE_URL=jdbc:postgresql://host/name keeps the data in PostgreSQL, see conformance/sql
# --persons ../example/expenses/persons.yaml invents persons; open the address after the word listening, plus
# the path that follows it, to choose one
# --code shop.ts loads the handwritten hooks that the module exports as `hooks`, by the names the weave file uses;
# a hook gets the call and tools, whose problemOf(status, detail) ends the call with that status; the module may
# export `stores` too, by the paths of their resources, see Embedding

# start nothing, say what is wrong with the files, play the scenarios, or compare two applications; a mistake or a failure ends with 1
node start/src/main.ts --weave ../example/orders/weave.yaml --check
node start/src/main.ts --weave ../example/orders/weave.yaml --scenarios ../example/orders/scenarios.yaml
# whether another application still fits the messages that go between the two
node start/src/main.ts --weave ../example/library/weave.yaml --fits ../example/desk/weave.yaml
```

## Running a package

`hexagon-run <folder>` runs a [packed application](../docs/running.md): it finds the weave file, the hooks and the page in the folder, and takes everything else from the environment.

```bash
PORT=8080 HEALTH_PORT=8081 node start/src/run/main.ts <folder>
```

## Embedding

Another program starts the application inside its own process with `hexagonOf` of `@de-braighter/hexagon-start`, as Java's starter weaves it into a Spring application. It takes what the command takes, with the environment as an argument:

```ts
import { hexagonOf } from "@de-braighter/hexagon-start";

const hexagon = await hexagonOf({ weave: "weave.yaml", environment: process.env, says: console.error });
const answer = await hexagon.endpoint(request); // a program with a server of its own hands it the requests
const server = await hexagon.listen(8080); // or the application serves them itself, as hexagon-start does
```

`hexagonOf` throws what is wrong with the files or the environment; the command prints it and ends with 1. `close()` ends the stores and their database; a server of `listen` and a broker that the program passed stay the program's to end. `endpoint` judges no Host header: `listen` refuses a host other than the loopback and the address of the sign-in with 421, as Java does, so a program with a server of its own must judge it there.

The files need no folder of the disk. `files` takes any `ApplicationFiles`, such as `memoryFilesOf`, which holds them by their paths; a host may read them from an archive or a database. `weave` and `page` are then paths among them; the modules of handwritten code and the invented persons stay files of the disk. `checkWeave` takes `files` too:

```ts
import { memoryFilesOf } from "@de-braighter/hexagon-core";

const files = memoryFilesOf({ "weave.yaml": weave, "openapi.yaml": contract }); // as bytes or as text
const hexagon = await hexagonOf({ weave: "weave.yaml", files });
```

A program that keeps items itself, such as containers that it starts and stops, gives a store for their resource. The contract, the states of the actions, the hooks, the roles, REST and MCP stay as they are:

```ts
import { conflictProblemOf, hexagonOf, type Store } from "@de-braighter/hexagon-start";

const deployments: Store = { ... }; // list, create, read, update, delete and snapshotOf
const hexagon = await hexagonOf({ weave: "weave.yaml", stores: new Map([["/deployments", deployments]]) });
```

- The name is the path of the resource in the weave file, or `part=/path` for a resource of a part, such as `library=/books`. A path or a part that is not there is refused at the start.
- The answer of the store counts, also after an action, so it may add values such as an address that comes into being only then.
- Each function gets the person who acts as its last argument, with `id`, `name` and `has(role)`, or `undefined` if nobody is signed in. So a store in front of another system can act there for this person. The application has judged the roles of the contract before.
- It throws a `Problem`, such as `conflictProblemOf("...")`, where a request is fine but cannot be carried out.
- The start makes no table for such a resource, and asks for no database where every resource has a store of the program. `close()` leaves the store to the program.
- Such a resource cannot send or receive messages, since the start keeps a message in the transaction of its change, and a store of the program has no part in that.

A module of handwritten code can bring such stores as well, for an application that is started by a command or as a package. It exports them beside its hooks, by the paths of its own resources:

```ts
export const stores = { "/deployments": deployments };
```

The same rules hold for them. Where the program gives a store for the same resource, that one counts. [Scenarios](../docs/scenarios.md) use neither: each begins with an empty application in memory.

A program without Node.js, such as a page in a browser, reads and checks the files with `applicationOf` of `core` alone.

A program can also judge an application without starting it. Neither function opens a port or a database:

```ts
import { checkWeave, playedScenariosOf } from "@de-braighter/hexagon-start";

await checkWeave({ weave: "weave.yaml" }); // throws what is wrong with the files, or what this build cannot serve
const results = await playedScenariosOf({ weave: "weave.yaml", scenarios: "scenarios.yaml" }); // each with its first failure, if any
```

`checkWeave` says nothing of a sign-in, which belongs to the place where the application runs. The [scenarios](../docs/scenarios.md) are played by requests, each with an empty application in memory, and fail in the words of the Java build; only the words of a wrong value are the validator's own.

## One package per aspect

Each Java module gets one package of the same name, such as `node/documents`. An adapter depends on `core`, on `schemas` below it, and on the package whose port it fills:

- `core` holds what every package needs, such as the JSON that keeps each digit, and nothing of Node.js. `schemas` judges a value against a schema of a contract, in the words of the Java build's validator. It reads its tables from the disk, so it stands beside `core`.
- `flow` holds the ports of the use cases and of the store, which `rest`, `messages` and `sql` use or fill.
- `flow` also holds the gate, the one entrance from outside. It alone decides what is hidden, where a part stands and who may call what. REST, the page and the door of agents only translate their protocol for it.
- `rest` holds the ports of a sign-in and of another door, which `security` and `mcp` fill.

So `sql` knows nothing of HTTP. Only `start` knows them all.

## Clean code

The checks enforce the rules where they can, so that a pull request does not depend on review alone:

| Rule | Check |
| :--- | :--- |
| A source file holds one concern and at most 200 lines | Biome `noExcessiveLinesPerFile` |
| A function stays below a cognitive complexity of 16 and 40 lines | Biome `noExcessiveCognitiveComplexity`, `noExcessiveLinesPerFunction` |
| No `any`, no `enum`, no non-null assertion | Biome, and `strict` in `tsconfig.base.json` |
| Only syntax that Node.js can strip, so tests run without a build | `erasableSyntaxOnly` |
| A value from outside stays `unknown` until a parser has checked it | Review |
| A name says what it holds, in whole words; a function that acts is a verb, one that derives a value the noun it returns | Review |
| Every member of a closed set is written through an `as const` object | Review |

The shared cases lie in [`conformance/`](../conformance).
