# Cases of the description

Every build must describe an application alike: the calls and messages it offers, the messages it needs, who sends to whom inside, what it hides, and the places somebody has to fill.
A description reads a weave file with the files it is made of, as the Java build's `Weaver.describe` does, and needs no code of the application.

`cases.json` names each case and the weave file it reads, from the root of the repository. `javaCommit` names the commit of the Java build the answers were taken from.
`answers/<name>.json` holds either `{ "description": … }` or `{ "raised": { "file": …, "problems": […] } }`.

- `description` holds `calls`, `sends`, `needs` (each with `address`, `by`, `call` and `explicit`, the value of `required` or null), `wired`, `hidden`, `open`, and the `required` and `optional` messages. Every list is sorted.
- `raised` names the first file whose problems end the read, and its problems, sorted. The order in which files are judged is part of the contract: first the parts that cannot be read, innermost first; then the claims of paths; then each file's declarations, outermost first; then each file's description, innermost first.
- A path of the machine in a problem is written from the root of the repository.

The examples come from `example/`, the four with rules (shop, renewal, chunks, versioned-renewal) among them, and the cases of mistakes from `fixtures/`, which borrow the files of `example/`.

`agreements.json` holds the cases of two applications whose messages have to fit, as `--fits` compares them: `one` and `other` are their weave files, `shared` the addresses that go between them, and `problems` what a receiver expects and does not get. A problem names an application by its weave file from the root of the repository.

## What the cases leave out

- A weave file whose form its schema refuses: the cases of the declarations hold those.
- What needs a registry or a catalogue: whether a part has a registry, whether an offer named by `set` exists, and that a contract cannot run.

## Who reads them

- Java: [`DescriptionCasesTest`](../../java/examples/src/test/java/cloud/debraighter/hexagon/examples/DescriptionCasesTest.java). With `-Dconformance.write=true` it writes the answers, for a person to review before they are committed.
- Node.js: [`node/core/test/descriptions.test.ts`](../../node/core/test/descriptions.test.ts), with the rules of `node/rules` behind the port `CompileRules`.
- The agreements: [`AgreementCasesTest`](../../java/examples/src/test/java/cloud/debraighter/hexagon/examples/AgreementCasesTest.java) and [`agreements.test.ts`](../../node/core/test/agreements.test.ts).
