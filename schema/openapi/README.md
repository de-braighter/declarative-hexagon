# The schemas of OpenAPI

`3.0.json` and `3.1.json` are the schemas that the [OpenAPI Initiative](https://github.com/OAI/OpenAPI-Specification) publishes for these versions, unchanged, under the Apache License 2.0. They were taken from the npm package `@seriousme/openapi-schema-validator` 2.12.0, which copies them. The `id` in each file names its edition.

An application checks its contract against them at the start. A field at a place where OpenAPI does not know it has no effect in any tool, and a misplaced `security` would leave a door open.
