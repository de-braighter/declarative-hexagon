import assert from "node:assert/strict";
import { describe, it } from "node:test";
import { fileURLToPath } from "node:url";
import { type JsonObject, memoryFilesOf } from "@de-braighter/hexagon-core";
import { bodyTextOf, type Request } from "@de-braighter/hexagon-rest";
import { conflictProblemOf, type HexagonOptions, hexagonOf, type Store } from "../src/index.ts";

const LENDING = fileURLToPath(new URL("../../../example/lending/weave.yaml", import.meta.url));
const LIBRARY = fileURLToPath(new URL("../../../example/library/weave.yaml", import.meta.url));
const LIBRARY_CODE = fileURLToPath(new URL("../../../example/library/code.ts", import.meta.url));

const CONTRACT = `
openapi: 3.1.0
info: { title: Deployments, version: "1" }
paths:
  /deployments:
    get: { responses: { "200": { description: All, content: { application/json: { schema: { type: array, items: { $ref: "#/components/schemas/Deployment" } } } } } } }
    post:
      requestBody: { content: { application/json: { schema: { $ref: "#/components/schemas/Deployment" } } } }
      responses: { "201": { description: Made, content: { application/json: { schema: { $ref: "#/components/schemas/Deployment" } } } } }
  /deployments/{id}:
    parameters: [ { name: id, in: path, required: true, schema: { type: string } } ]
    get: { responses: { "200": { description: One, content: { application/json: { schema: { $ref: "#/components/schemas/Deployment" } } } } } }
  /deployments/{id}/start:
    parameters: [ { name: id, in: path, required: true, schema: { type: string } } ]
    post: { responses: { "200": { description: Started, content: { application/json: { schema: { $ref: "#/components/schemas/Deployment" } } } } } }
components:
  schemas:
    Deployment:
      type: object
      required: [name]
      properties:
        id: { type: string, readOnly: true }
        name: { type: string }
        status: { type: string, readOnly: true, enum: [stopped, running], default: stopped }
        address: { type: string, readOnly: true }
`;
const WEAVE = `
openapi: openapi.yaml
resources:
  /deployments: { state: status, actions: { start: { from: stopped, to: running } } }
`;

/** A store of the program: it knows an address once the deployment runs, and refuses a second one of the same name. */
const deploymentsOf = (): Store => {
  const itemsById = new Map<string, JsonObject>();
  const refuseTaken = ({ name }: JsonObject): void => {
    if ([...itemsById.values()].some((item) => item.name === name)) {
      throw conflictProblemOf(`There is a deployment named ${String(name)}`);
    }
  };
  return {
    list: async () => ({ items: [...itemsById.values()], total: itemsById.size }),
    create: async (item) => {
      refuseTaken(item);
      itemsById.set(String(item.id), item);
      return item;
    },
    read: async (id) => {
      const item = itemsById.get(id);
      return item === undefined ? undefined : { item };
    },
    update: async (item) => {
      const stored = { ...item, address: "http://localhost:9000" };
      itemsById.set(String(item.id), stored);
      return stored;
    },
    delete: async (id) => {
      itemsById.delete(id);
    },
    snapshotOf: async () => undefined,
  };
};

const optionsOf = (stores: ReadonlyMap<string, Store>): HexagonOptions => ({
  weave: "weave.yaml",
  files: memoryFilesOf({ "weave.yaml": WEAVE, "openapi.yaml": CONTRACT }),
  stores,
});

const requestOf = (method: string, path: string, body = ""): Request => ({
  method,
  path,
  headers: new Map([["content-type", "application/json"]]),
  body: new TextEncoder().encode(body),
});

describe("a resource with a store of the program", () => {
  it("answers what this store answers, also after an action", async () => {
    const said: string[] = [];
    const stores = new Map([["/deployments", deploymentsOf()]]);
    const hexagon = await hexagonOf({ ...optionsOf(stores), says: (line) => said.push(line) });
    const created = await hexagon.endpoint(requestOf("POST", "/deployments", '{"name":"shop"}'));
    const { id } = JSON.parse(bodyTextOf(created));
    const started = await hexagon.endpoint(requestOf("POST", `/deployments/${id}/start`));
    assert.deepEqual(JSON.parse(bodyTextOf(started)), {
      id,
      name: "shop",
      status: "running",
      address: "http://localhost:9000",
    });
    const taken = await hexagon.endpoint(requestOf("POST", "/deployments", '{"name":"shop"}'));
    assert.equal(taken.status, 409);
    assert.match(bodyTextOf(taken), /There is a deployment named shop/);
    // The start keeps nothing, so it neither needs a database nor says where the data goes.
    assert.deepEqual(said, []);
    await hexagon.close();
  });
  it("asks for no database that nothing would use", async () => {
    const hexagon = await hexagonOf({
      ...optionsOf(new Map([["/deployments", deploymentsOf()]])),
      environment: { DATABASE_URL: "jdbc:postgresql://nowhere.invalid/none" },
    });
    assert.equal((await hexagon.endpoint(requestOf("GET", "/deployments"))).status, 200);
    await hexagon.close();
  });
});

describe("the stores that a program gives", () => {
  it("must belong to a resource of the contract", async () => {
    await assert.rejects(
      hexagonOf(optionsOf(new Map([["/deployment", deploymentsOf()]]))),
      /- stores: there is no resource \/deployment, known are \[\/deployments\]/,
    );
  });
  it("belong to a resource of a part by its name and path, which must have no messages", async () => {
    const lending = (name: string): HexagonOptions => ({
      weave: LENDING,
      code: [`library=${LIBRARY_CODE}`],
      stores: new Map([[name, deploymentsOf()]]),
    });
    await assert.rejects(
      hexagonOf(lending("library=/loans")),
      /\/loans: a resource with a store of the program cannot send or receive messages/,
    );
    await assert.rejects(hexagonOf(lending("librry=/loans")), /the code names the part librry/);
  });
  it("leave the other resources with the store of the start", async () => {
    const said: string[] = [];
    const hexagon = await hexagonOf({
      weave: LIBRARY,
      code: [LIBRARY_CODE],
      stores: new Map([
        ["/books", { ...deploymentsOf(), list: async () => ({ items: [{ id: "own" }], total: 1 }) }],
      ]),
      says: (line) => said.push(line),
    });
    const books = await hexagon.endpoint(requestOf("GET", "/books"));
    assert.deepEqual(JSON.parse(bodyTextOf(books)), [{ id: "own" }]);
    const members = await hexagon.endpoint(requestOf("GET", "/members"));
    assert.deepEqual(JSON.parse(bodyTextOf(members)), []);
    assert.match(said.join("\n"), /The data lives in memory/);
    await hexagon.close();
  });
});
