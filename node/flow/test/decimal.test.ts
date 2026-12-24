import { strictEqual } from "node:assert/strict";
import { describe, it } from "node:test";
import { decimalOrderOf, isWholeText, plainTextOf } from "../src/decimal.ts";

describe("decimals as texts", () => {
  it("writes an exponent plain", () => {
    strictEqual(plainTextOf("1E+2"), "100");
    strictEqual(plainTextOf("1.5e-3"), "0.0015");
  });
  it("orders by value, not by text", () => {
    strictEqual(Math.sign(decimalOrderOf("10", "9.5")), 1);
    strictEqual(decimalOrderOf("2.50", "2.5"), 0);
  });
  it("knows a whole number", () => {
    strictEqual(isWholeText("1E+2"), true);
    strictEqual(isWholeText("1.5"), false);
  });
});
