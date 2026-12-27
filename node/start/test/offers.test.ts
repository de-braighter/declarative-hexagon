import assert from "node:assert/strict";
import { randomUUID } from "node:crypto";
import { describe, it } from "node:test";
import { fileURLToPath } from "node:url";
import { memoryFilesOf } from "@de-braighter/hexagon-core";
import type { Broker } from "@de-braighter/hexagon-messages";
import { bodyTextOf, type Request } from "@de-braighter/hexagon-rest";
import pg from "pg";
import { type HexagonOptions, hexagonOf } from "../src/hexagon.ts";

const exampleOf = (name: string): string =>
  fileURLToPath(new URL(`../../../example/${name}`, import.meta.url));

/** The address of a PostgreSQL to run on; without it the test of a lasting database does not run. */
const ADDRESS = process.env.POSTGRES_URL;

const CONTRACT = `
openapi: 3.1.0
info: { title: Things, version: "1" }
paths:
  /things:
    get: { responses: { "200": { description: All, content: { application/json: { schema: { type: array, items: { $ref: "#/components/schemas/Thing" } } } } } } }
    post:
      requestBody: { content: { application/json: { schema: { $ref: "#/components/schemas/Thing" } } } }
      responses: { "201": { description: Made, content: { application/json: { schema: { $ref: "#/components/schemas/Thing" } } } } }
components: { schemas: { Thing: { type: object, properties: { id: { type: string, readOnly: true }, name: { type: string } } } } }
`;

/** Two parts of one kind, of which the weave file chooses something by set. */
const thingsWith = (choices: string): HexagonOptions => ({
  weave: "weave.yaml",
  files: memoryFilesOf({
    "weave.yaml": `parts:\n  kept: { use: things.yaml, at: /kept }\n  lost: { use: things.yaml, at: /lost }\nset: { ${choices} }\n`,
    "things.yaml": "openapi: openapi.yaml\nresources: { /things: {} }\n",
    "openapi.yaml": CONTRACT,
  }),
});

const requestOf = (method: string, path: string, body = ""): Request => ({
  method,
  path,
  headers: new Map([["content-type", "application/json"]]),
  body: new TextEncoder().encode(body),
});

describe("what a weave file chooses with set", () => {
  it("starts with what this start offers", async () => {
    const hexagon = await hexagonOf({
      weave: exampleOf("lending-local/weave.yaml"),
      code: [`lending.library=${exampleOf("library/code.ts")}`],
    });
    assert.equal((await hexagon.endpoint(requestOf("GET", "/library/books"))).status, 200);
    await hexagon.close();
  });
  it("is refused where the start does not have it, with what it has", async () => {
    await assert.rejects(
      hexagonOf(thingsWith("lost.store: postgres")),
      /set: the catalogue has no 'postgres' for lost\.store, known are \[broker in the process, database in memory, rest\]/,
    );
    await assert.rejects(
      hexagonOf(thingsWith("lost.store: rest")),
      /set: lost\.store takes a store, and 'rest' is a http/,
    );
  });
  it("cannot be the broker in the process where a broker outside carries the messages", async () => {
    const outside: Broker = {
      isInProcess: () => false,
      publish: async () => ({}),
      subscribe: () => undefined,
      start: async () => undefined,
    };
    await assert.rejects(
      hexagonOf({ weave: exampleOf("lending-local/weave.yaml"), broker: outside }),
      /the catalogue has no 'broker in the process' for broker/,
    );
  });
});

/** Makes a schema of its own for a test, and answers the address that names it. */
const newSchemaOf = async (address: string): Promise<string> => {
  const schema = `set_${randomUUID().replaceAll("-", "")}`;
  const client = new pg.Client({ connectionString: address.replace(/^jdbc:/, "") });
  await client.connect();
  await client.query(`create schema ${schema}`);
  await client.end();
  return `${address}&currentSchema=${schema}`;
};

describe("a database in memory for one part", { skip: ADDRESS === undefined }, () => {
  it("stands beside the lasting one of the others", async () => {
    const options = {
      ...thingsWith("lost.store: database in memory"),
      environment: { DATABASE_URL: await newSchemaOf(ADDRESS ?? "") },
    };
    const first = await hexagonOf(options);
    for (const part of ["kept", "lost"]) {
      const made = await first.endpoint(requestOf("POST", `/${part}/things`, '{"name":"shovel"}'));
      assert.equal(made.status, 201, bodyTextOf(made));
    }
    await first.close();
    const second = await hexagonOf(options);
    const countOf = async (part: string): Promise<number> =>
      JSON.parse(bodyTextOf(await second.endpoint(requestOf("GET", `/${part}/things`)))).length;
    assert.deepEqual([await countOf("kept"), await countOf("lost")], [1, 0]);
    await second.close();
  });
});
