import assert from "node:assert/strict";
import { PassThrough } from "node:stream";
import { describe, it } from "node:test";
import { stdioBrokerOf } from "../src/stdio-broker.ts";

/** The lines that the broker has written so far. */
const linesOf = (output: PassThrough): readonly string[] =>
  String(output.read() ?? "")
    .split("\n")
    .filter((line) => line !== "");

import { deliveryOf, subscriptionOf } from "./deliveries.ts";

describe("stdioBrokerOf", () => {
  it("names each subscription, then handles a delivery and answers it", async () => {
    const input = new PassThrough();
    const output = new PassThrough();
    const broker = stdioBrokerOf(input, output);
    const heard: string[] = [];
    broker.subscribe(
      subscriptionOf("a", async (payload) => {
        heard.push(String(payload.id));
      }),
    );
    broker.subscribe(
      subscriptionOf("b", async () => {
        throw new Error("cannot");
      }),
    );
    assert.deepEqual(linesOf(output), ['{"subscribe":"a"}', '{"subscribe":"b"}']);
    broker.open();
    input.write('{"deliver":1,"subscription":0,"payload":{"id":"x"}}\n');
    input.write('{"deliver":2,"subscription":1,"payload":{}}\n');
    await new Promise((resolve) => setTimeout(resolve, 20));
    assert.deepEqual(heard, ["x"]);
    assert.deepEqual(linesOf(output), [
      '{"delivered":1,"failure":null}',
      '{"delivered":2,"failure":"cannot"}',
    ]);
  });
});

describe("stdioBrokerOf, when lines go wrong", () => {
  it("answers a delivery to a subscription it does not have as a failure, and skips a line that is no JSON", async () => {
    const input = new PassThrough();
    const output = new PassThrough();
    stdioBrokerOf(input, output).open();
    input.write("not json\n");
    input.write('{"deliver":1,"subscription":3,"payload":{}}\n');
    await new Promise((resolve) => setTimeout(resolve, 20));
    assert.deepEqual(linesOf(output), ['{"delivered":1,"failure":"This process has no subscription 3"}']);
  });

  it("fails a publish that waits when the test's broker has gone", async () => {
    const input = new PassThrough();
    const broker = stdioBrokerOf(input, new PassThrough());
    broker.open();
    const publish = broker.publish(deliveryOf("a", {}));
    input.end();
    await assert.rejects(publish, /has gone/);
  });
});

describe("stdioBrokerOf, when it publishes", () => {
  it("ends a publish only once the test's broker has answered it", async () => {
    const input = new PassThrough();
    const output = new PassThrough();
    const broker = stdioBrokerOf(input, output);
    broker.open();
    let ended = false;
    const publish = broker.publish(deliveryOf("a", { price: 2.5 })).then(() => {
      ended = true;
    });
    await new Promise((resolve) => setTimeout(resolve, 20));
    assert.deepEqual(linesOf(output), ['{"publish":"a","number":1,"payload":{"price":2.5}}']);
    assert.equal(ended, false);
    input.write('{"published":1}\n');
    await publish;
    assert.equal(ended, true);
  });
});
