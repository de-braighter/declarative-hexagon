# Declarative Ports and Adapters

**We write software the wrong way. We write the same solution again and again, instead of writing it once and saying where it applies.**

## The problem

An application has to manage customers. So we write a controller, a service, a repository and tests. Then articles are added. We copy everything, replace "Customer" with "Article" and are done.

```java
class CustomerService {
  Customer create(Customer customer) {
    customer.setId(newId());
    return customerRepository.save(customer);
  }
}

class ArticleService {
  Article create(Article article) {
    article.setId(newId());
    return articleRepository.save(article);
  }
}
```

After thirty business objects, every layer has thirty classes and thirty test classes. They all say the same thing. The one difference that matters gets lost among them.

This counts as clean, because each single class is clean. But a copy is a decision that can no longer be changed in one place. Code generators and AI make the copying faster. Each copy still has to be read, tested and kept in step.

## The change of mind

The usual question is: *How do I program this case?*

A more useful question is: ***What is different about this case?***

Everything that is not different has already been solved and should not be written again. What is different should be visible, and nothing else.

## The four steps

### 1. Find the abstraction

Look for what repeats, and give it a name. CRUD is the clearest example: create, read, update, delete, list. Three parts return for every business object. Ports and adapters has names for them that do not depend on any technology: the **driving adapter** receives the request, the **use case** does the work, and the **driven adapter** talks to a store. In this example the driving adapter speaks REST and the store is an SQL database, but it could just as well be a NoSQL store.

What the application offers is already written down in the OpenAPI definition. It says which resources, operations and properties exist. There is no need to program that again.

The same holds for search. If `available`, `sort`, `limit` and `offset` are parameters in the contract, it is already clear what is meant: filter, sort and page.

### 2. Write the skeleton with defaults

For each of the three parts there is exactly **one delegate**. It serves all resources and covers the normal case completely.

```mermaid
flowchart LR
  O["OpenAPI"] --> W["weave.yaml"]
  W --> R["Driving adapter delegate (REST)"] --> S["Use case delegate (CRUD)"] --> P["Driven adapter delegate (SQL)"]
  H["Hooks"] -.-> R
  H -.-> S
  H -.-> P
```

One structure, the call, travels through all three parts and back. Every part handles it in the same way:

```java
<I, O> void handle(Call<I, O> call) {
  before(call);   // hook, normally does nothing
  apply(call);    // the work of this part, then on to the next part
  after(call);    // hook, normally does nothing
}
```

A delegate only has to say what `apply` means for its part. The call is generic: every operation declares the type that goes in and the type that comes out, so parts and hooks stay typed although they share one structure.

### 3. Open hooks for deviations

Where a case may deviate, the skeleton has a named point. Ordinary code is attached there. You override that one step and not the whole flow. If that is not enough, you replace the whole delegate with a class of your own, for this one resource. The port stays the same, and the other parts do not notice.

This holds for any hexagon, not only for CRUD. Whatever the operation and whatever the technology, a call passes the same three parts on its way in and on its way back. In each part the flow is before, apply, after, and all of them work on the same call. That gives every operation the same six points for hooks:

![The hooks in the lifecycle of any hexagon: before and after each operation in the driving adapter, the use case and the driven adapter](lifecycle-hexagon.svg)

The CRUD example fills this pattern with five operations, see [the hooks of the example](lifecycle.svg).

### 4. Configure where it is needed

The OpenAPI definition stays plain standard, without custom extensions. A separate file weaves it together with the delegates and names the special cases:

```yaml
openapi: openapi.yaml
rules: rules.yaml

delegates: { driving: rest, usecase: crud, driven: sql }

resources:
  /customers: {}                          # all default
  /articles:                              # the table has another name
    table: product
    columns: { label: product_name }
    hooks:
      driven.query: priceLimit       # a special query
  /contracts:                             # a business rule of its own
    hooks:
      usecase.beforeCreate: limitDuration
      usecase.beforeUpdate: limitDuration
    ruleBindings:
      limitDuration:
        rule: limitDuration
        inputs: {months: proposed.months}
  /currencies:                            # one part replaced entirely
    driven: fixedCurrencies
```

When reading this, you see at once what is special about contracts. In thirty copied classes you would have had to search for it. If something does not fit together, the application does not start and says what is missing.

## The same holds for tests

Tests are copied even more freely than code. Yet they have a skeleton too:

```text
For every resource:
  What was created can be read again.
  What was deleted is gone.
  What does not exist answers "not found".
  Every search parameter filters, sorts or pages correctly.
  What the contract does not offer is rejected.
```

You write this once and run it for every resource. The example data is in the OpenAPI definition.
A new resource is tested automatically. Independent business tests still verify the outcomes of declared rules such as `limitDuration`.

## The proof in numbers

A claim like this needs a measurement. The numbers are meant to show what a team gains, not to rank one way of working above another. Three small examples were each built twice on the same stack: once declared, and once the usual way with a controller, a service and a repository for each resource. Both builds keep the same contracts and pass the same tests.

| Built twice | Declared | The usual way |
| :--- | ---: | ---: |
| [Library](../example/library): books and members, loans with approval, three messages | 2 files, 47 lines | 18 files, 826 lines |
| [Desk](../example/desk): the other end of the library's messages | 2 files, 20 lines | 8 files, 275 lines |
| [Master data](../example/masterdata): a catalog and three systems that keep a copy | 7 files, 62 lines | 25 files, 819 lines |
| Together | 11 files, 129 lines | 51 files, 1920 lines |

Every line counts that is neither blank nor a comment. [`tools/count.py`](../tools/count.py) prints the measured numbers of this section. The stack has no framework on either side, so the usual builds write by hand what a framework would give them. More on that [below](#three-ways-to-pay).

### The price list

Taken apart, the measurement gives a price for each building block. Prices marked with "about" are parts of a measured whole.

| Building block | The usual way | Declared |
| :--- | ---: | ---: |
| The first application: starting, wiring, HTTP helpers | 141 | 3 |
| Each further application that borrows the helpers | 29 | 3 |
| A resource with create, read, update, delete | 183 | 1 |
| Search and paging on a resource | 56 | 0 |
| States on a resource | about 40 | 2 |
| An action that changes the state, such as an approval | about 6 | 1 |
| A message sent | about 4 | 1 |
| A message received | about 9 | 1 |
| A copy of a resource in another system, kept in step by messages | 163 | 15 |
| A business rule | the same | the same |

A declared application with a business rule also needs a few lines to start it and to register the rule, 23 in the library. Without special cases it has no code at all.

Every row of the usual way is paid again for each resource, in each application, in each system that takes part. That is the lever. The declared side pays by the line.

### Three ways to pay

The skeleton has 1757 lines. Who writes them decides how the bill looks.

**The usual way** has no skeleton and pays the left column every time.

**Declared, with a skeleton of your own.** You write the skeleton once, as this repository did. Projected from the price list, it is paid back by nine simple resources, for example two applications with five each. Or by three kinds of master data that three systems copy, or one kind that nine systems copy. The three small examples of this repository together already do it: 129 lines and the skeleton make 1886, against 1920.

**Declared, with the skeleton as a ready-made library.** Then the 1757 lines are not yours to write, and there is nothing to pay back: the right column applies from the first resource. What counts instead is what counts for every dependency. Someone has to maintain it, you have to trust it, and your team has to learn it.

This third way is also the fair one to compare with how applications are usually built today, which is with a ready-made framework. With a framework, a resource costs fewer lines than the 183 measured here. That was not measured. But what the framework leaves is still written per resource: the controller, the service, the repository, the mapping and their tests. The declared side does not replace a framework. Its delegates can sit on top of one, as [with Spring Boot](spring.md).

### An example bill

A small landscape, projected with the price list: one application keeps eight kinds of master data and tells three other systems about every change. One of those three is an ordering system with four resources of its own, two of them with an approval in three steps, four messages sent and two received.

| | The usual way | Declared, own skeleton | Declared, ready-made skeleton |
| :--- | ---: | ---: | ---: |
| 4 applications | 228 | 12 | 12 |
| 8 kinds of master data with CRUD, each change sent | about 1570 | 40 | 40 |
| 24 copies in three systems | 3912 | 360 | 360 |
| Ordering: 4 resources, 2 approvals, 6 messages | about 890 | 20 | 20 |
| The skeleton | 0 | 1757 | 0 |
| Total | about 6610 | about 2190 | about 430 |

### What the lines do not show

**The copy is measurable.** Of the 183 lines for members, 156 are the lines for books with the name replaced, 85 percent. Of the lines of the usual desk, 87 percent are the lines for loans. The three usual receivers of master data are the same 192 lines three times. This is not careless work. Without a skeleton there is no other place to put what is the same.

**The tests do not care how it was built.** [One suite](../java/examples/src/test/java/cloud/debraighter/hexagon/examples/ContractSuite.java) reads the contracts and the weave file and derives the tests: 53 for the library, 17 for the desk, 15 for the catalog, 11 for each receiver. It talks to an application only over HTTP and the broker, so it runs unchanged against both builds, and against the [Spring applications](spring.md) made from the same declarations. Because both keep the same contracts, the builds can even be mixed: tests play [library and desk](../java/examples/src/test/java/cloud/debraighter/hexagon/examples/TogetherTest.java) and [catalog and receivers](../java/examples/src/test/java/cloud/debraighter/hexagon/examples/MasterDataTest.java) together in every pairing of declared and usual builds.

**The contract is the one place to change.** A generator such as [Schemathesis](https://schemathesis.readthedocs.io) tests any application against its OpenAPI definition. Run against both builds of the library, it first found the same gaps in the contract on both sides. Then the contract was made stricter. The declared build followed without a changed line, because it reads the contract. The usual build needed 17 new lines in three files to follow, among them the fix for a fault that had been there from the start.

**A message is described once.** The desk and the receivers of master data do not describe their messages again. Their AsyncAPI files point to the channels of the sender and read them from the other end. The usual builds repeat the form of each message as code. The skeleton itself has [one delegate for messages](../java/messages/src/main/java/cloud/debraighter/hexagon/messages/MessageDelegate.java) and uses the same code on both sides of the hexagon: as a driving adapter where the application receives, as a driven adapter where it sends.

**An item is described once, too.** A contract may refer to another file with `$ref`: to a whole schema, as the receivers of master data do with the product of the catalog, or to a single property, as the [desk](../example/desk/openapi.yaml) does with the id, the book, the member and the days of a loan. The reference says that both applications mean the same thing, which an equal name does not. The skeleton puts what is borrowed in its place when it reads the contract. Such a reference stands alone, because anything beside it would change what the other file describes.

### What is left out

The contracts are not counted, because they are written either way: about 25 lines of OpenAPI for a simple resource. An AsyncAPI file that only points to the contract of another application is counted as declared. Tests of the contract are not counted, because a generator can produce them either way. What a generator for OpenAPI cannot know is what the weave file declares, which action is allowed in which state and which message belongs to which operation. In the library, 21 of the 53 tests come from there.

The messages go through a broker inside the process. A real one is one more adapter, such as the one for [NATS](running.md#messages-between-applications), and is left out on both sides. The prices for messages rest on a small base, one message received and two sent, and are rougher than those for resources.

## What changes

| Today | Declarative |
| :--- | :--- |
| A new case is a copy. | A new case is a piece of contract and one line. |
| An improvement has to be repeated everywhere. | An improvement takes effect everywhere. |
| The special hides among the same. | Only the special is written down. |
| Tests grow with the number of cases. | Handwritten tests grow with the number of deviations. |
| Code shows how it is done. | The declaration shows what applies. |

## What changes for the developer

Today a large part of the work is copying: take the last case, rename it and adapt it. With this design that work disappears. What remains is the part that needs judgment:

- **Designing the contract.** What does the application offer, with which names, types and rules? The API becomes the place where the thinking happens.
- **Configuring.** Which delegate, which store and which hook apply where?
- **Programming the difference.** The rule that really is special. And the skeleton itself, written once and written well.

The developer moves from copying code to designing the API and configuring the application.

## Objections

**"That is just a framework."** The means are old: templates, defaults, hooks and configuration exist in every language. But we mostly leave them to the frameworks and keep copying in our own code. The point here is to think about your own application this way.

**"A wrong abstraction is worse than a copy."** That is true. So wait until the repetition really shows, and keep the way out open. If a skeleton needs more and more switches, it is two skeletons.

**"Then we end up programming in YAML."** No. The configuration names and connects. As soon as something has to be decided or computed, it belongs into a hook, as code.

**"I want real types for my items."** The skeleton treats an item as data, because its shape comes from the contract. If you want `Contract` with `months()` instead, generate the types from the same contract. A generator at build time gives the compiler and the editor everything. A typed view at run time, an interface backed by the data, needs no build step but is only checked at start. Either way the generator is a layer on top: the delegates stay the same, and generated code is derived from the declaration and never edited by hand.

**"You can no longer see what happens."** The skeleton is ordinary code that you can read and debug. It is one place instead of thirty.

## In one sentence

**Write what is the same once, declare where it applies, and program only the difference.**

## Scope

The [implementation in Java](../java) shows the idea with CRUD, with actions on an item, with events, with rules and with a simple [page](ui.md) from the same declarations.
