# Scenarios

A scenario says what people do with an application and what must come of it. It stands beside the contract, in the words of the application:

```yaml
persons: persons.yaml
scenarios:
  An expense needs a lead:
    - { as: Sam, do: create, at: /expenses, with: { title: Train, amount: 12.5 }, name: train, then: { status: open } }
    - { as: Sam, do: approve, item: train, refused: 403 }
    - { as: Lea, do: approve, item: train, then: { status: approved } }
```

```sh
Start --scenarios example/expenses/scenarios.yaml example/expenses/weave.yaml
```

The [Node.js build](../node) does the same with `--weave example/expenses/weave.yaml --scenarios example/expenses/scenarios.yaml`.

Each scenario gets an empty application of its own, which keeps its data in memory. `DATABASE_URL` is not used. When a scenario fails, the output names the step and the difference, and the command ends with a code other than 0. The [schema](../schema/scenarios.schema.json) describes the form.

## A step

| Key | Meaning |
| :--- | :--- |
| `as` | Who acts: a name from the file under `persons`, which has the form of [invented persons](../README.md#who-may-do-what). Without it nobody is signed in |
| `do` | `create`, `list`, `read`, `update`, `delete`, or an action of the contract |
| `at` | The path of a resource, for `create` and `list` |
| `item` | The name of an item from a step before, for everything else |
| `with` | What is entered: properties, the input of an action, or the search of a list. `{ item: train }` stands for the id of an item, also as a value inside an entry of a list. An entry itself never stands for an id |
| `name` | What a new item is called from now on |
| `then` | What the answer holds. For an item, some of its properties, and `null` for one without a value. For a list, exactly its items, from all of its pages unless `with` names a `limit` or an `offset`. Their order counts if `with` has a `sort` |
| `refused` | The status with which the application says no, or `{ status: 400, property: amount }`. For a mistake inside a list, `at: /lines/1/quantity` names the place too |

A step that says nothing about its end must succeed.

An `update` changes what `with` names. The rest stays as this person has seen it, and `null` empties a property.

**Everybody acts on what they have seen.** A person sees an item before the first change of it and after each change of their own, and `read` looks again. If the contract [declares `ETag`](../README.md#changes-by-several-people), a change of something that somebody else has changed meanwhile is therefore refused with 412.

## Before the first step

A wrong name would make a scenario pass or fail for the wrong reason. So the persons, resources, actions, properties and items are compared with the contract first, and all mistakes are reported together. If a step expects 401 or 403, another step in the file must have a person who may do the same.

## With code of your own

`Start` knows no hooks. An application that has some runs its scenarios from a test, with its own registry:

```java
List<Scenarios.Result> results = Scenarios.read(file).run(weaveFile, database -> Library.code(Start.registry(database, new InMemoryBroker())));
```

The scenarios of the [library](../example/library/scenarios.yaml) run like this. Those of [expenses](../example/expenses/scenarios.yaml), [tasks](../example/tasks/scenarios.yaml) and [orders](../example/orders/scenarios.yaml) need no code. The Node.js build loads such code with `--code`, as for a start.

## On the page

The same file describes what people do on the [page](ui.md). A test plays the scenarios of the three examples there, in a Chrome of its own: every person signs in, and links, buttons and fields are found by role and name, never by their place in the page.

| Step | On the page |
| :--- | :--- |
| Succeeds | It can be done with the mouse and the keyboard, the page says so, and shows what `then` expects |
| `refused: 401` or `403` | The page does not offer it, and the service refuses it for this reason |
| `refused: 409` for an action | The page does not offer it once it shows the present state, and the service refuses it for this reason |
| `refused: 412` | The page says so, and offers the latest state |
| Every other `refused` | The page shows a reason, and shows it at the field if the step names a property |

```sh
CHROME=/usr/bin/google-chrome mvn test -pl examples -am -Dtest=PageScenariosTest -Dsurefire.failIfNoSpecifiedTests=false   # in java/
```

Without the variable `CHROME` this test does not run. The [driver](../java/examples/src/test/java/cloud/debraighter/hexagon/examples/PageVisit.java) is part of the tests. It goes by the names that a view declares, and by the addresses and the few words of the page itself, such as Delete. So it also drives [another page](ui.md#another-page) that keeps these, with `PAGE=folder`. For a page that names things differently, implement `Scenarios.Way`.

## Limits

- An application [made of others](../README.md#applications-as-parts) has no scenarios yet. Those of its parts run for each part.
- What arrives or leaves by message is not a step yet.
- A step does an action with one item. An [action with several items](store.md#an-action-with-several-items) is not a step yet.
- A step cannot wait or set the time.
