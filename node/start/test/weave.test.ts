import assert from "node:assert/strict";
import { describe, it } from "node:test";
import { fileURLToPath } from "node:url";
import { diskFileOf } from "@de-braighter/hexagon-files";
import { memoryBrokerOf } from "@de-braighter/hexagon-messages";
import { bodyTextOf, endpointOf, type Request } from "@de-braighter/hexagon-rest";
import { DatabaseKind } from "@de-braighter/hexagon-sql";
import { servedApplicationOf } from "../src/weave.ts";

const MEMORY = { kind: DatabaseKind.memory } as const;
const servedOf = (weave: string, broker = memoryBrokerOf()) =>
  servedApplicationOf(diskFileOf(weave), broker, MEMORY, () => undefined);

const CATALOG = fileURLToPath(new URL("../../../example/masterdata/catalog/weave.yaml", import.meta.url));
const FORMATS = fileURLToPath(new URL("fixtures/formats/weave.yaml", import.meta.url));
const NESTED = fileURLToPath(new URL("fixtures/nested/weave.yaml", import.meta.url));
const SHOP = fileURLToPath(new URL("../../../example/shop/weave.yaml", import.meta.url));
const SHOP_FLOW = fileURLToPath(new URL("../../../conformance/suites/shop-flow/weave.yaml", import.meta.url));
const DESK = fileURLToPath(new URL("../../../example/desk/weave.yaml", import.meta.url));
const RENEWAL = fileURLToPath(new URL("../../../example/renewal/weave.yaml", import.meta.url));
const VERSIONED_RENEWAL = fileURLToPath(
  new URL("../../../example/versioned-renewal/weave.yaml", import.meta.url),
);

const requestOf = (method: string, path: string, body = ""): Request => ({
  method,
  path,
  headers: new Map([["content-type", "application/json"]]),
  body: new TextEncoder().encode(body),
});

describe("servedApplicationOf", () => {
  it("serves the catalog: what was created can be read", async () => {
    const endpoint = endpointOf((await servedOf(CATALOG)).servedByPath);
    const created = await endpoint(requestOf("POST", "/products", '{"name":"Lamp"}'));
    assert.equal(created.status, 201);
    const id = JSON.parse(bodyTextOf(created) || "{}").id;
    const read = await endpoint(requestOf("GET", `/products/${id}`));
    assert.deepEqual(JSON.parse(bodyTextOf(read) || "{}"), { id, name: "Lamp" });
  });

  it("sends what the catalog created on its channel, once it is stored", async () => {
    const broker = memoryBrokerOf();
    const endpoint = endpointOf((await servedOf(CATALOG, broker)).servedByPath);
    const created = await endpoint(requestOf("POST", "/products", '{"name":"Lamp"}'));
    assert.deepEqual(broker.published("product.created"), [JSON.parse(bodyTextOf(created) || "{}")]);
  });

  it("refuses what it cannot serve yet, such as the handwritten code of the shop", async () => {
    await assert.rejects(
      servedOf(SHOP),
      /cannot serve this yet:\n- \/articles: the hook 'priceLimit' at driven.query\n- \/currencies: parts other than rest, crud and sql$/,
    );
  });
  it("serves the actions and the rule of the shop without its handwritten code", async () => {
    const served = await servedOf(SHOP_FLOW, memoryBrokerOf());
    assert.deepStrictEqual([...served.servedByPath.keys()].sort(), ["/claims", "/contracts", "/customers"]);
  });
  it("refuses a format it does not check as Java does, rather than let it pass unchecked", async () => {
    await assert.rejects(servedOf(FORMATS), /the format idn-email of 'mail'/);
  });
  it("keeps a list and an object, as the Java build does", async () => {
    const endpoint = endpointOf((await servedOf(NESTED)).servedByPath);
    const box = { tags: ["red", "big"], note: { text: "fragile" }, address: { city: "Bern" } };
    const created = await endpoint(requestOf("POST", "/boxes", JSON.stringify(box)));
    assert.equal(created.status, 201);
    const listed = await endpoint(requestOf("GET", "/boxes"));
    const [stored] = JSON.parse(bodyTextOf(listed) || "[]");
    assert.deepEqual({ ...stored, id: undefined }, { ...box, id: undefined });
  });
});

describe("servedApplicationOf with actions and rules", () => {
  it("serves actions that a message starts or that send one, as the desk has them", async () => {
    const served = await servedOf(DESK);
    await served.close();
  });
  it("serves rules that give outputs or read the stored item, such as those of the renewal", async () => {
    const served = await servedOf(RENEWAL);
    await served.close();
  });
  it("refuses a rule that records its decisions, such as those of the versioned renewal", async () => {
    await assert.rejects(
      servedOf(VERSIONED_RENEWAL),
      /- \/contracts: the hook 'newTerm' at usecase.beforeCreate\n- \/contracts: the hook 'reviseTerm' at usecase.beforeUpdate$/,
    );
  });
});
