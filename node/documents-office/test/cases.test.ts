import assert from "node:assert/strict";
import { it } from "node:test";
import { officeCasesText, stored, wholeCases } from "./cases.ts";

it("shows in Word and Excel what the shared cases hold", async () => {
  assert.equal(officeCasesText(await wholeCases()), stored());
});
