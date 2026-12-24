import assert from "node:assert/strict";
import { describe, it } from "node:test";
import { fileURLToPath } from "node:url";
import { endpointOf, type Request } from "@de-braighter/hexagon-rest";
import { wovenOf } from "../src/weave.ts";

const CATALOG = fileURLToPath(new URL("../../../example/masterdata/catalog/weave.yaml", import.meta.url));
const SHOP = fileURLToPath(new URL("../../../example/shop/weave.yaml", import.meta.url));

const requestOf = (method: string, path: string, body = ""): Request => ({
  method,
  path,
  headers: new Map([["content-type", "application/json"]]),
  body: new TextEncoder().encode(body),
});

describe("wovenOf", () => {
  it("serves the catalog: what was created can be read", async () => {
    const endpoint = endpointOf(wovenOf(CATALOG).servedByPath);
    const created = await endpoint(requestOf("POST", "/products", '{"name":"Lamp"}'));
    assert.equal(created.status, 201);
    const id = JSON.parse(created.body ?? "{}").id;
    const read = await endpoint(requestOf("GET", `/products/${id}`));
    assert.deepEqual(JSON.parse(read.body ?? "{}"), { id, name: "Lamp" });
  });

  it("names what it leaves out, such as the messages of the catalog", () => {
    assert.deepEqual(wovenOf(CATALOG).omissions, [
      "/products: sends and receives no messages, since this build has no broker yet",
    ]);
  });

  it("refuses what it cannot serve yet, such as the rule bindings of the shop", () => {
    assert.throws(() => wovenOf(SHOP), /cannot serve this yet/);
  });
});
