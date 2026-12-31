import assert from "node:assert/strict";
import { it } from "node:test";
import { withoutSecrets } from "../src/secrets.ts";

it("hides what the contract calls writeOnly or a password, and nothing else", () => {
  const properties = new Map([
    ["name", { type: "string" }],
    ["key", { type: "string", writeOnly: true }],
    ["word", { type: "string", format: "password" }],
    ["missing", { type: "string", writeOnly: true }],
  ]);
  assert.deepEqual(withoutSecrets({ properties }, { name: "shop", key: "1234", word: "abc" }), {
    name: "shop",
    key: "hidden",
    word: "hidden",
  });
});
