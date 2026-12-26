import assert from "node:assert/strict";
import { describe, it } from "node:test";
import { isObject } from "@de-braighter/hexagon-core";
import { jsonOfText, textOfJson } from "@de-braighter/hexagon-flow";
import { memoryBrokerOf } from "../src/memory-broker.ts";

import { deliveryOf, subscriptionOf } from "./deliveries.ts";

describe("memoryBrokerOf", () => {
  it("delivers to every receiver of a channel and remembers what it published", async () => {
    const broker = memoryBrokerOf();
    const heard: string[] = [];
    broker.subscribe(
      subscriptionOf("a", async (payload) => {
        heard.push(`first ${textOfJson(payload)}`);
      }),
    );
    broker.subscribe(
      subscriptionOf("a", async (payload) => {
        heard.push(`second ${textOfJson(payload)}`);
      }),
    );
    await broker.publish(deliveryOf("a", { id: "1" }));
    assert.deepEqual(heard, ['first {"id":"1"}', 'second {"id":"1"}']);
    assert.deepEqual(broker.published("a"), [{ id: "1" }]);
    assert.deepEqual(broker.published("b"), []);
  });

  it("keeps a receiver's failure from the sender and from the other receivers", async () => {
    const broker = memoryBrokerOf();
    let heard = 0;
    broker.subscribe(
      subscriptionOf("a", async () => {
        throw new Error("cannot");
      }),
    );
    broker.subscribe(
      subscriptionOf("a", async () => {
        heard += 1;
      }),
    );
    await broker.publish(deliveryOf("a", {}));
    assert.equal(heard, 1);
    assert.deepEqual(broker.failures(), ["a: cannot"]);
  });

  it("keeps every digit of a decimal, as Jackson's deepCopy does", async () => {
    const broker = memoryBrokerOf();
    const payload = jsonOfText('{"price":2.50,"big":12345678901234567890}');
    assert.ok(isObject(payload));
    await broker.publish(deliveryOf("a", payload));
    assert.deepEqual(broker.published("a").map(textOfJson), ['{"price":2.5,"big":12345678901234567890}']);
  });
});
