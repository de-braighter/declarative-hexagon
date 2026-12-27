import assert from "node:assert/strict";
import { describe, it } from "node:test";
import { fileURLToPath } from "node:url";
import { addressOf, bodyTextOf, type Request } from "@de-braighter/hexagon-rest";
import { hexagonOf } from "../src/index.ts";

const CATALOG = fileURLToPath(new URL("../../../example/masterdata/catalog/weave.yaml", import.meta.url));
const EXPENSES = fileURLToPath(new URL("../../../example/expenses/weave.yaml", import.meta.url));
const PERSONS = fileURLToPath(new URL("../../../example/expenses/persons.yaml", import.meta.url));

const requestOf = (method: string, path: string, body = ""): Request => ({
  method,
  path,
  headers: new Map([["content-type", "application/json"]]),
  body: new TextEncoder().encode(body),
});

describe("hexagonOf", () => {
  it("answers requests inside the process, without a server", async () => {
    const hexagon = await hexagonOf({ weave: CATALOG });
    const created = await hexagon.endpoint(requestOf("POST", "/products", '{"name":"Lamp"}'));
    assert.equal(created.status, 201);
    const id = JSON.parse(bodyTextOf(created) || "{}").id;
    const read = await hexagon.endpoint(requestOf("GET", `/products/${id}`));
    assert.deepEqual(JSON.parse(bodyTextOf(read) || "{}"), { id, name: "Lamp" });
    await hexagon.close();
  });

  it("serves the same application over HTTP once it listens", async () => {
    const hexagon = await hexagonOf({ weave: CATALOG });
    const server = await hexagon.listen(0);
    try {
      const answer = await fetch(new URL("products", addressOf(server)));
      assert.equal(answer.status, 200);
    } finally {
      server.close();
      await hexagon.close();
    }
  });

  it("takes as many bytes in a request as its host says", async () => {
    const body = '{"name":"Lamp"}';
    const hexagon = await hexagonOf({ weave: CATALOG, maxRequestBytes: body.length });
    assert.equal((await hexagon.endpoint(requestOf("POST", "/products", body))).status, 201);
    assert.equal((await hexagon.endpoint(requestOf("POST", "/products", `${body} `))).status, 413);
    await hexagon.close();
  });

  it("tells where the data lives, as the command does", async () => {
    const lines: string[] = [];
    const hexagon = await hexagonOf({ weave: CATALOG, says: (line) => lines.push(line) });
    assert.deepEqual(lines, ["The data lives in memory and is gone when the application ends"]);
    await hexagon.close();
  });

  it("throws what is wrong with the weave file", async () => {
    await assert.rejects(hexagonOf({ weave: "/nowhere/weave.yaml" }));
  });

  it("signs in the invented persons of a file, where the start is told one", async () => {
    const hexagon = await hexagonOf({ weave: EXPENSES, persons: PERSONS });
    assert.notEqual(hexagon.signIn, undefined);
    assert.match(hexagon.persons?.start ?? "", /^\//);
    await hexagon.close();
  });
});
