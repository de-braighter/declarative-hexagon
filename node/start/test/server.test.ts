import assert from "node:assert/strict";
import { describe, it } from "node:test";
import { addressOf, startServer } from "../src/server.ts";

describe("startServer", () => {
  it("answers every request with 501 as a problem", async () => {
    const server = await startServer(0);
    try {
      const response = await fetch(new URL("customers", addressOf(server)));
      assert.equal(response.status, 501);
      assert.equal(response.headers.get("content-type"), "application/problem+json");
      assert.deepEqual(await response.json(), {
        status: 501,
        detail: "The Node.js implementation does not serve resources yet.",
      });
    } finally {
      await new Promise((resolve) => server.close(resolve));
    }
  });
});
