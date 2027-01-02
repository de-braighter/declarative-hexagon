# Cases of the declarations

Every build must read a weave file and the contracts it names into the same model, and find the same problems of the start.

`cases.json` names each case and the weave file it reads, from the root of the repository. `javaCommit` names the commit of the Java build the answers were taken from.
`answers/<name>.json` holds the answer: either `{ "refused": true }`, when the weave file or a contract cannot be read at all, or `{ "model": …, "problems": […] }`.

- `model` holds what a build reads from the files, and nothing that a registry adds: the title, the files of `ui` and `documents`, the `parts`, what `hide` names, the messages that are `required`, the channels of AsyncAPI, and every resource with its contract and its differences from the weave file.
  Paths of files are written from the folder of the weave file. Lists whose order means nothing, such as operations, are sorted.
- `problems` are sorted. A path of the machine in a problem is written from the root of the repository.
- `refused` does not compare the words of the refusal: two YAML readers and two validators of JSON Schema word it differently.

The examples come from `example/`, the cases of mistakes from `fixtures/`, and the cases of rule bindings from `fixtures/bind/`, which `bind_cases.py` writes and [BIND.md](BIND.md) records, which borrow the contracts of `example/` where they can.
The cases of `fixtures/fit/`, which `fit_cases.py` writes, hold when a list of an item fits a rule: what lies inside it, its bounds, its references and what may be null.
The cases of `fixtures/action/`, which `action_cases.py` writes, hold what a rule before an action may read, what must have filled it, and what it may say.
The cases of `fixtures/asking/`, which `asking_cases.py` writes, hold what a rule may ask of other items, what it may compare with, and how a build writes the question.
The cases of `fixtures/totals/`, which `totals_cases.py` writes, hold which totals of an item a build takes, and what it says to the others.
The cases of `fixtures/numbers/`, which `numbers_cases.py` writes, hold which consecutive numbers of an item a build takes, and what it says to the others.
The cases of `fixtures/due/`, which `due_cases.py` writes, hold which actions may be due by themselves, and what a build says to the others.
The cases of `fixtures/together/`, which `together_cases.py` writes, hold how a contract offers an action with several items, and what a build says to the others.
The cases of `fixtures/seen/`, which `seen_cases.py` writes, hold how a resource may say who sees a property, and what a build says to the others.
The cases of `fixtures/first/`, which `first_cases.py` writes, hold which inputs of a rule may take the first of several sources that has a value, and what a build says to the others.
The cases of `fixtures/own/`, which `own_cases.py` writes, hold how a resource may say whose its items are, and what a build says to the others.
The cases of `fixtures/history/`, which `history_cases.py` writes, hold which histories of other items a build takes, and what it says to the others.

The cases of `fixtures/files/`, which `files_cases.py` writes, hold the same for files at other items.
The cases of `fixtures/groups/`, which `groups_cases.py` writes, hold which groups of other items a build takes, and what it says to the others.
Some fixtures hold how Java reads YAML, which every build must follow: scalars as YAML 1.1 reads them (`on` and `off` are booleans, `1_000` a number), and an alias in a weave file or an AsyncAPI contract as the name of its anchor, while one in an OpenAPI contract stands for what it names.
The cases of `fixtures/reader/`, which `reader_cases.py` writes, hold how Java keeps what a value of JavaScript loses:
- names in the order of the file, a name that looks like an integer or `__proto__` included;
- a decimal as Jackson's BigDecimal without its trailing zeros: `1.0` is the text `1` and `2.50` is `2.5`, and a decimal is never true, so `readOnly: 1.0` is not read-only.
- a decimal is never equal to a whole number (`enum: [1.0]` differs from `enum: [1]`), and a bound or an example value keeps every digit;
- `e3` is a text, and a float in base 60 such as `1:30.5` refuses the file.

The cases of `fixtures/apart/`, which `apart_cases.py` writes, hold what the readers of YAML 1.1 and 1.2 read apart, which refuses a weave file and every contract, as it refuses a `ui.yaml`: a tag, such as `!!str`, the plain `!` and `!<!>`, an alias as a key, and a line broken by U+0085, U+2028 or U+2029. A tag in a later document of the file changes nothing, since a build reads only the first; such a line break refuses the whole text. A file that a contract refers to and that holds them cannot be read, as any other.

The words of a schema validator are not compared, with one exception: a value of the wrong type is named `<found> found, <expected> expected`, as Java's validator names it, `1.0` a number and `1` an integer.

## What the cases leave out

- The checks across parts: a file that would be its own part, a part without a weave file, and two parts that answer the same requests. [The cases of the description](../descriptions/README.md) hold them.
- Everything that needs a registry, such as a hook that is not registered.
- Whether an entry of `hide` matches anything: the cases of the description hold it.
- A contract that breaks the schema of OpenAPI in any other way than a field at the wrong place: two validators word such a mistake differently.

## Who reads them

- Java: [`DeclarationsCasesTest`](../../java/examples/src/test/java/cloud/debraighter/hexagon/examples/DeclarationsCasesTest.java). With `-Dconformance.write=true` it writes the answers from the Java build, for a person to review before they are committed.
- Node.js: [`node/core/test/declarations.test.ts`](../../node/core/test/declarations.test.ts).
