import assert from "node:assert/strict";
import { describe, it } from "node:test";
import { fileURLToPath } from "node:url";
import { bodyTextOf } from "@de-braighter/hexagon-rest";
import { type Hexagon, type HexagonOptions, hexagonOf } from "../src/index.ts";

/** Its bills have photos of the default size. */
const FILES: HexagonOptions = {
  weave: fileURLToPath(new URL("../../../conformance/sql/fixtures/files/weave.yaml", import.meta.url)),
};
const MEBIBYTE = 1_048_576;

const askOf = (hexagon: Hexagon, method: string, path: string, body?: object, accept = "application/json") =>
  hexagon.endpoint({
    method,
    path,
    headers: new Map([
      ["accept", accept],
      ...(body === undefined ? [] : [["content-type", "application/json"] as const]),
    ]),
    body: new TextEncoder().encode(body === undefined ? "" : JSON.stringify(body)),
  });

const madeBy = async (
  hexagon: Hexagon,
  path: string,
  body: object,
): Promise<{ id: string; size: number }> => {
  const answer = await askOf(hexagon, "POST", path, body);
  assert.equal(answer.status, 201, bodyTextOf(answer));
  return JSON.parse(bodyTextOf(answer) ?? "");
};

describe("the files of an item", () => {
  it("may be larger than any other request", async () => {
    const hexagon = await hexagonOf(FILES);
    try {
      const { id: bill } = await madeBy(hexagon, "/bills", { customer: "Ada" });
      const photo = Buffer.alloc(3 * MEBIBYTE, "photo");
      const made = await madeBy(hexagon, "/bill-files", {
        bill,
        type: "image/png",
        content: photo.toString("base64"),
      });
      assert.equal(made.size, photo.length);
      const read = await askOf(hexagon, "GET", `/bill-files/${made.id}`, undefined, "image/png");
      assert.equal(read.status, 200);
      assert.ok(read.body instanceof Uint8Array && photo.equals(read.body));
      const long = await askOf(hexagon, "POST", "/bills", { customer: "x".repeat(MEBIBYTE) });
      assert.equal(long.status, 413);
    } finally {
      await hexagon.close();
    }
  });

  for (const path of ["/bills", "/bill-files"]) {
    it(`are no matter of a store of the program at ${path}`, async () => {
      const store = {
        list: async () => ({ items: [], total: 0 }),
        create: async () => ({}),
        read: async () => undefined,
        update: async () => ({}),
        delete: async () => undefined,
        snapshotOf: async () => undefined,
      };
      await assert.rejects(
        hexagonOf({ ...FILES, stores: new Map([[path, store]]) }),
        /have files, nor be some/,
      );
    });
  }
});
