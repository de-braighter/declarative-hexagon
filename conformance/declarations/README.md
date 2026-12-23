# Cases of the declarations

Every build must read a weave file and the contracts it names into the same model, and find the same problems of the start.

`cases.json` names each case and the weave file it reads, from the root of the repository. `javaCommit` names the commit of the Java build the answers were taken from.
`answers/<name>.json` holds the answer: either `{ "refused": true }`, when the weave file or a contract cannot be read at all, or `{ "model": …, "problems": […] }`.

- `model` holds what a build reads from the files, and nothing that a registry adds: the title, the files of `ui` and `documents`, the `parts`, what `hide` names, the messages that are `required`, the channels of AsyncAPI, and every resource with its contract and its differences from the weave file.
  Paths of files are written from the folder of the weave file. Lists whose order means nothing, such as operations, are sorted.
- `problems` are sorted. A path of the machine in a problem is written from the root of the repository.
- `refused` does not compare the words of the refusal: two YAML readers and two validators of JSON Schema word it differently.

The examples come from `example/`, and the cases of mistakes from `fixtures/`, which borrow the contracts of `example/` where they can.

## What the cases leave out

- Weave files that name `rules`: compiling and binding rules belongs to the module of rules, and their examples join these cases when it stands.
- The checks across parts: a file that would be its own part, a part without a weave file, and two parts that answer the same requests. They are made where the parts are woven.
- Everything that needs a registry, such as a hook that is not registered.
- Whether an entry of `hide` matches anything: that is checked where the parts are woven.

## Who reads them

- Java: [`DeclarationsCasesTest`](../../java/examples/src/test/java/cloud/debraighter/hexagon/examples/DeclarationsCasesTest.java). With `-Dconformance.write=true` it writes the answers from the Java build, for a person to review before they are committed.
- Node.js: [`node/core/test/declarations.test.ts`](../../node/core/test/declarations.test.ts).
