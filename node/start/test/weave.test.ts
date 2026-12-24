import assert from "node:assert/strict";
import { describe, it } from "node:test";
import { fileURLToPath } from "node:url";
import { memoryBrokerOf } from "@de-braighter/hexagon-messages";
import { endpointOf, type Request } from "@de-braighter/hexagon-rest";
import { servedApplicationOf } from "../src/weave.ts";

const CATALOG = fileURLToPath(new URL("../../../example/masterdata/catalog/weave.yaml", import.meta.url));
const FORMATS = fileURLToPath(new URL("fixtures/formats/weave.yaml", import.meta.url));
const NESTED = fileURLToPath(new URL("fixtures/nested/weave.yaml", import.meta.url));
const SHOP = fileURLToPath(new URL("../../../example/shop/weave.yaml", import.meta.url));

const requestOf = (method: string, path: string, body = ""): Request => ({
  method,
  path,
  headers: new Map([["content-type", "application/json"]]),
  body: new TextEncoder().encode(body),
});

describe("servedApplicationOf", () => {
  it("serves the catalog: what was created can be read", async () => {
    const endpoint = endpointOf(servedApplicationOf(CATALOG, memoryBrokerOf()).servedByPath);
    const created = await endpoint(requestOf("POST", "/products", '{"name":"Lamp"}'));
    assert.equal(created.status, 201);
    const id = JSON.parse(created.body ?? "{}").id;
    const read = await endpoint(requestOf("GET", `/products/${id}`));
    assert.deepEqual(JSON.parse(read.body ?? "{}"), { id, name: "Lamp" });
  });

  it("sends what the catalog created on its channel, once it is stored", async () => {
    const broker = memoryBrokerOf();
    const endpoint = endpointOf(servedApplicationOf(CATALOG, broker).servedByPath);
    const created = await endpoint(requestOf("POST", "/products", '{"name":"Lamp"}'));
    assert.deepEqual(broker.published("product.created"), [JSON.parse(created.body ?? "{}")]);
  });

  it("refuses what it cannot serve yet, such as the rule bindings of the shop", () => {
    assert.throws(() => servedApplicationOf(SHOP, memoryBrokerOf()), /cannot serve this yet/);
  });
  it("refuses a format it does not check as Java does, rather than let it pass unchecked", () => {
    assert.throws(() => servedApplicationOf(FORMATS, memoryBrokerOf()), /the format idn-email of 'mail'/);
  });
  it("refuses a list and an object, which the Java build keeps", () => {
    assert.throws(
      () => servedApplicationOf(NESTED, memoryBrokerOf()),
      /cannot serve this yet:\n- \/boxes: the list or object 'tags'\n- \/boxes: the list or object 'note'\n- \/boxes: the list or object 'address'$/,
    );
  });
});
