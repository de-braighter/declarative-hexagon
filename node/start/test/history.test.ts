import assert from "node:assert/strict";
import { describe, it } from "node:test";
import { fileURLToPath } from "node:url";
import { bodyTextOf } from "@de-braighter/hexagon-rest";
import { type Hexagon, type HexagonOptions, hexagonOf } from "../src/index.ts";

/** Its bills have a history that outlives them. */
const HISTORY: HexagonOptions = {
  weave: fileURLToPath(new URL("../../../conformance/sql/fixtures/history/weave.yaml", import.meta.url)),
};

const askOf = async (hexagon: Hexagon, method: string, path: string, body?: object) => {
  const answer = await hexagon.endpoint({
    method,
    path,
    headers: new Map(body === undefined ? [] : [["content-type", "application/json"]]),
    body: new TextEncoder().encode(body === undefined ? "" : JSON.stringify(body)),
  });
  assert.ok(answer.status < 300, `${method} ${path}: ${answer.status} ${bodyTextOf(answer)}`);
  return JSON.parse(bodyTextOf(answer) ?? "null");
};

describe("the history of an item", () => {
  it("has ids that follow each other as the changes do, also within one millisecond", async () => {
    const hexagon = await hexagonOf(HISTORY);
    const count = 300;
    try {
      const bills: string[] = [];
      for (let amount = 0; amount < count; amount += 1) {
        bills.push((await askOf(hexagon, "POST", "/bills", { amount })).id);
      }
      const entries: { id: string; bill: string }[] = await askOf(hexagon, "GET", "/bill-changes");
      assert.deepEqual(
        entries.map(({ bill }) => bill),
        bills,
      );
      const ids = entries.map(({ id }) => id);
      assert.deepEqual(ids, [...new Set(ids)].sort());
    } finally {
      await hexagon.close();
    }
  });

  for (const path of ["/bills", "/bill-changes"]) {
    it(`is no matter of a store of the program at ${path}`, async () => {
      const store = {
        list: async () => ({ items: [], total: 0 }),
        create: async () => ({}),
        read: async () => undefined,
        update: async () => ({}),
        delete: async () => undefined,
        snapshotOf: async () => undefined,
      };
      await assert.rejects(hexagonOf({ ...HISTORY, stores: new Map([[path, store]]) }), /history/);
    });
  }
});
