import { strictEqual } from "node:assert/strict";
import { describe, it } from "node:test";
import { jsonStringOf } from "../src/json-string.ts";

describe("jsonStringOf writes a text as Jackson does", () => {
  it("escapes each half of a lone surrogate in capitals", () => {
    strictEqual(jsonStringOf("\uD83Dx"), '"\\uD83Dx"');
  });
  it("uses the short escapes and leaves a slash and DEL raw", () => {
    strictEqual(jsonStringOf('a\n"\\/\u007f'), '"a\\n\\"\\\\/\u007f"');
  });
  it("writes another control as \\u00XX in capitals", () => {
    strictEqual(jsonStringOf("\u001f"), '"\\u001F"');
  });
});
