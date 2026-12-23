# @de-braighter/hexagon-core

Reads a weave file and the contracts it names, and checks that they fit together, as the Java build's `Declarations` does.
`declarationsOf(weaveFile)` answers the resources, the channels and every problem; a weave file of a wrong form throws `Refused`, a file that cannot be read `Unreadable`.
`modelOf` writes the declarations in the form of the shared cases in [`conformance/declarations`](../../conformance/declarations), which the test reads.

The rules stand behind a port, `CompileRules`. Without the package of the rules, `compileNoRules` refuses a weave file that names rules.

## Dependencies

- `yaml` reads YAML. `yaml-scalar.ts` resolves its plain scalars as Jackson does for Java, by YAML 1.1, and `yaml-file.ts` reads a key twice and an alias as Java reads the file of each kind.
- `ajv` checks the weave file against `schema/weave.schema.json` and a contract of OpenAPI 3.1 against its schema; `ajv-draft-04` checks OpenAPI 3.0, whose schema is of draft 4.

## What it leaves out

- The checks across parts: a part that would be its own part, a part without a weave file, two parts that answer the same requests, and whether an entry of `hide` matches anything. They follow in a later step of S1.
- The words of a mistake that a schema finds: ajv words it otherwise than networknt for Java, so a case compares only that the file is refused.
