# Shared cases

The Java and the Node.js build show the same behaviour. This folder holds the cases that prove it, once, so that no copy of them exists.

Each aspect that both builds hold gets a folder of its own here, named like its module, such as `documents/`.
Its README says what one case holds and which test of each build reads it.

## The form of a case

A case is data, never code: an input and the answer that both builds must give for it.

```json
{
  "cases": [
    { "name": "a sentence that says what the case shows", "input": {}, "answer": {} }
  ]
}
```

- `name` is unique in its file and says what the case shows, so that a failing test names it.
- `input` is what the build is given, `answer` what it must give back. A rejection is an answer too, named by its code.
- A folder may give its cases another form where this one does not fit. Its README must then describe the form.

## Rules

- A case is added first, and both builds must then pass it. A case that one build fails is a fault of that build, not of the case.
- A case must not name two answers. Where a platform makes the builds differ, such as the locale data of Java and Node.js, the case file must say so in the case.
- A build reads the cases from this folder, never from a copy.
- Every edge case that is settled becomes a case here, so that no build answers it alone. A build that throws on an input is wrong: it must name a problem, and a case holds that problem.

## Whole applications

Where an aspect is judged through a running application, the cases are the contract, the weave file and the test skeleton [`ContractSuite`](../java/examples/src/test/java/cloud/debraighter/hexagon/examples/ContractSuite.java).
The suites talk to the application over HTTP only. [`NodeProcess`](../java/examples/src/test/java/cloud/debraighter/hexagon/examples/NodeProcess.java) starts the Node.js build with a weave file.
[`HttpContractSuite`](../java/examples/src/test/java/cloud/debraighter/hexagon/examples/HttpContractSuite.java) holds the part of the skeleton that needs no broker, and `ContractSuite` adds the events. Each `…NodeTest` of the master data runs the whole skeleton against the Node.js build, which joins the suite's broker as [`messages/`](messages/README.md) describes. `ShopFlowNodeTest` runs the suite of the shop on [`suites/shop-flow/`](suites/shop-flow/weave.yaml): the shop without the articles and the currencies, whose handwritten parts the Node.js build cannot load yet. `TasksNodeTest` runs the suite of the tasks with the hook `meet` of [`suites/tasks/code.ts`](suites/tasks/code.ts), which asks the test to let two callers meet. `HookOrderTest` runs a hook before and after every operation of [`suites/hooks/`](suites/hooks/weave.yaml) in both builds and compares the order, also where a call ends early. `HookChangeTest` gives both builds the hooks of [`suites/hook-changes/`](suites/hook-changes/weave.yaml), which change an item in place, replace it and refuse a call, and compares the answers. [`chunks/`](chunks/README.md) holds the steps of the chunk worker. [`ui/`](ui/README.md) holds the view of the page and the problems of `ui.yaml`. [`http/`](http/README.md), [`messages/`](messages/README.md), [`sql/`](sql/README.md) and [`sign-in/`](sign-in/README.md) hold the edge cases of HTTP, of messages, of the SQL store and of the sign-in at a provider that both builds answer alike.
