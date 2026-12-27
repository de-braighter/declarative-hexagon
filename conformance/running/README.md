# Cases of a package and its run

Every build must read the same `package.yaml` and the same variables of the environment, with the same words for what is wrong. [`docs/running.md`](../../docs/running.md) says what holds.

| File | `input` | `answer` |
| :--- | :--- | :--- |
| `manifests.json` | `manifest`, the text of a `package.yaml`, and `build`, the version of the build that reads it | `manifest` with every member, or `problems` in their order |
| `environments.json` | `environment`, the variables. `{folder}` stands for a folder that holds the file `password` with `pass word` and an end of line | `settings`, or `problems` in their order |

In `settings`, `start` holds the variables of the database and of the sign-in as the start of a weave file then reads them. `healthPort`, `publicAddress` and `maxRequestBytes` are absent where nothing names them.

[`node/start/test/run/cases.test.ts`](../../node/start/test/run/cases.test.ts) asks the Node.js build, and [`RunCasesTest`](../../java/examples/src/test/java/cloud/debraighter/hexagon/examples/RunCasesTest.java) the Java build. The cases were written by hand from the specification, and no build has written their answers.
