# Start here

This page is for two readers: whoever builds an application on Declarative Hexagon, and whoever changes the project itself.
It says what the parts are, what happens to a call, where a change belongs, and how to try each of them.
The [concept](concept.md) explains why the project exists. This page does not repeat it.

## What it is

Declarative Hexagon runs an application from a few files. The files say what is special about the application.
The runtime brings what every application needs: REST, checks of each value, a store, a page, roles and tools for agents.
Code is needed only where an application does something that no file can say.

The name comes from the architecture ports and adapters, also called hexagonal. A call passes three parts in it:

| Part | What it does | What the project brings for it |
| :--- | :--- | :--- |
| Driving adapter | Takes a call from outside and translates it | REST, messages, the door for agents |
| Use case | Does what the domain asks for | Create, read, update, delete, list, and actions that change a state |
| Driven adapter | Keeps the data | PostgreSQL, or memory while you try things out |

## The words

| Word | Meaning |
| :--- | :--- |
| Contract | `openapi.yaml` and `asyncapi.yaml`: the data, its limits, the calls, the messages and the roles. Plain OpenAPI and AsyncAPI |
| Resource | One path of the contract with its items, such as `/orders` |
| Weave file | `weave.yaml`: names the contracts, and says for each resource what differs from the default |
| Hook | A named point before or after the work of a part, such as `usecase.beforeCreate` |
| Rule | A decision or a calculation in `rules.yaml`, which a hook names. It needs no code |
| Action | A call that moves an item from one state to another, such as `approve` |
| Part | In a weave file made of weave files, one of the applications inside. In the flow of a call, one of the three parts above |
| Package | A folder with all files of one application and a `package.yaml`, which never changes once it has its version |

## What happens to a call

```mermaid
flowchart LR
  Caller["Page, program or agent"] --> Driving["Driving adapter"]
  Broker["Broker"] --> Driving
  Driving --> UseCase["Use case"]
  UseCase --> Driven["Driven adapter"]
  Driven --> Store[("Store")]
  Rules["Rules and hooks"] -.-> UseCase
```

1. At the start, the runtime reads all files and compares them with each other. A mistake ends the start and names the file.
2. A call arrives. The runtime checks the person against the roles, then each value against the contract.
3. The use case asks the hooks and rules that stand before the operation. Each of them may refuse the call or change the item.
4. The store writes the item. Messages that the weave file names are kept with the same change, and leave after it.
5. The answer goes back the same way. A refusal says which property is wrong, so a form can show it at the right field.

The page at `/ui/` and the tools for agents use the same operations. So the same roles and rules hold for them.

## Your first application

You need Node.js 24 and no copy of this repository. Make an empty folder with two files.

`openapi.yaml` says what a note is, and which calls there are:

```yaml
openapi: 3.1.0
info: { title: Notes, version: "1" }
paths:
  /notes:
    get:
      responses:
        "200": { description: The notes, content: { application/json: { schema: { type: array, items: { $ref: "#/components/schemas/Note" } } } } }
    post:
      requestBody: { required: true, content: { application/json: { schema: { $ref: "#/components/schemas/Note" } } } }
      responses:
        "201": { description: The note, content: { application/json: { schema: { $ref: "#/components/schemas/Note" } } } }
components:
  schemas:
    Note:
      type: object
      required: [text]
      properties:
        id: { type: string, readOnly: true }
        text: { type: string, minLength: 1, maxLength: 200 }
```

`weave.yaml` says that nothing about it is special:

```yaml
openapi: openapi.yaml

resources:
  /notes: {}
```

Check the files, then start them:

```bash
npx @de-braighter/hexagon-start --weave weave.yaml --check
npx @de-braighter/hexagon-start --weave weave.yaml --port 8080
```

Call it from a second terminal, or open `http://localhost:8080/ui/`:

```bash
curl localhost:8080/notes --json '{"text": "Buy milk"}'
curl localhost:8080/notes --json '{"text": ""}'   # refused with 400, since the contract wants one character
```

The data lies in memory and is gone when the process ends. With `DATABASE_URL` it lies in PostgreSQL, see [the store](store.md).

### Add what is special

A note that holds only spaces passes the contract. A hook can refuse it. Write `hooks.ts` beside the other files:

```ts
export const hooks = {
  refuseBlank: (call, tools) => {
    if (call.input.text.trim() === "") {
      throw tools.problemOf(422, "A note needs a word");
    }
  },
};
```

Name the hook in `weave.yaml`:

```yaml
resources:
  /notes:
    hooks:
      usecase.beforeCreate: refuseBlank
```

Start it with the code:

```bash
npx @de-braighter/hexagon-start --weave weave.yaml --code hooks.ts --port 8080
```

### Pack it

A `package.yaml` turns the folder into a package, which any environment with containers can run:

```yaml
name: notes
version: "1.0.0"
hexagon: "0.2"
```

```bash
PORT=8080 HEALTH_PORT=8081 npx -p @de-braighter/hexagon-start hexagon-run .
```

[Packed and run](running.md) says what a package holds, and what the environment gives it.

## Where a change of an application belongs

Take the first row that fits. A lower row costs more to keep.

| You want to | Change | Read |
| :--- | :--- | :--- |
| Add a field, a limit, a call or a role | `openapi.yaml` | [Sign-in](sign-in.md) for roles |
| Let a call move an item from one state to another | The path in `openapi.yaml`, and `actions` in `weave.yaml` | [Beyond CRUD](patterns.md) |
| Decide or calculate something | `rules.yaml`, and its binding in `weave.yaml` | [Rules](rules.md) |
| Send or receive a message | `asyncapi.yaml` and `weave.yaml` | [Beyond CRUD](patterns.md#events) |
| Change how the page looks | `ui.yaml` | [The page](ui.md) |
| Print an item or save it as a file | `documents.yaml` | [Documents](documents.md) |
| Keep data that exists when the contract changes | `migrations.yaml` | [The store](store.md#when-the-contract-changes) |
| Say how people use it, and have that checked | `scenarios.yaml` | [Scenarios](scenarios.md) |
| Do what none of these can say | A hook in `hooks.ts`, or in Java | [Hooks](../README.md#hooks) |

## Where a change of the project belongs

Two builds run the same files: one in Java and one in Node.js. They must answer alike.
So a change of behaviour belongs into both, and a shared case proves it.

| Folder | What lies there |
| :--- | :--- |
| [`conformance/`](../conformance) | Cases as data: an input and the answer that both builds must give |
| [`schema/`](../schema) | The form of each file as JSON Schema |
| [`java/`](../java) | The Java build, one module for each aspect, and the generator and the starter for Spring Boot |
| [`node/`](../node) | The Node.js build, one package for each aspect, and some smaller ones below them |
| [`ui/`](../ui) | The page that both builds serve |
| [`example/`](../example) | Applications that show one thing each, and that the tests run |
| [`site/`](../site) | The website |

Most aspects have the same name in both builds:

| Aspect | What it holds |
| :--- | :--- |
| `core` | Reading and comparing the files. In Java also the flow of a call, which Node.js keeps in `flow` |
| `rest`, `messages`, `nats`, `mcp` | The ways in and out |
| `crud`, `approval` | The use cases in Java. Node.js keeps them in `flow` |
| `rules` | The language of the rules in Node.js. Java keeps it in `core` |
| `sql` | The store |
| `security` | The sign-in |
| `ui`, `documents` | The page and the documents |
| `start` | All of them together |

An aspect must not know more than it needs. In Java that is `core` and the module whose port it fills.
In Node.js it may also be a package below it, such as `flow` or `schemas`. Only `start` knows them all.

A change goes this way:

1. Open an issue and wait for a short yes. A typo needs none. See [contributing](../CONTRIBUTING.md).
2. Add the case to `conformance/`, or a test where no case fits.
3. Change both builds until they pass it. Where one build cannot do it yet, its start must refuse the file and say so.
4. Change the schema if a file gets a new word, and the page in `docs/` that explains it.
5. Run the checks below, and open a small pull request. Sign each commit off with `git commit -s`.

A merge changes nothing for those who use the project. They get it with the next [release](releasing.md). Only a change under `site/` goes live with the merge.

## Build it and test it

For Java you need Java 21, Maven and, for some tests, Node.js 24:

```bash
cd java
mvn test
mvn compile exec:java -pl examples -am   # the shop, at http://localhost:8080/ui/
```

For Node.js:

```bash
cd node
npm ci
npm run check
npm test
node start/src/main.ts --weave ../example/orders/weave.yaml --check
node start/src/main.ts --weave ../example/orders/weave.yaml --scenarios ../example/orders/scenarios.yaml
```

The Node.js build runs from its TypeScript sources, so there is no build step. Before a pull request, run `mvn verify` too.

## What to read next

| If you want to | Read |
| :--- | :--- |
| Understand the idea and its price | [Concept](concept.md) |
| See a whole application without code | [`example/orders`](../example/orders), then [`example/lending`](../example/lending) |
| Embed the runtime into a program of your own | [Node.js](../node/README.md#embedding), [Spring Boot](spring.md) |
| Run an application for others | [Packed and run](running.md) |
| Let an agent use an application | [Agents](agents.md) |

## What this page does not claim

- It names the main parts and not every option. The page of each subject is the reference.
- The two builds do not hold the same features yet. The [README of Node.js](../node/README.md) names what it refuses.
- Before version 1.0, a new minor version may change the form of a file.
