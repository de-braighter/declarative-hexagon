import { strictEqual, throws } from "node:assert/strict";
import { describe, it } from "node:test";
import { decodedOf } from "../src/url-decoding.ts";

describe("decodedOf decodes as java.net.URLDecoder does", () => {
  it("reads a plus as a space only in a form", () => {
    strictEqual(decodedOf("a+b", true), "a b");
    strictEqual(decodedOf("a+b", false), "a+b");
  });
  it("reads a run of escapes as UTF-8", () => {
    strictEqual(decodedOf("%E2%82%AC", true), "€");
  });
  it("replaces an encoded surrogate once", () => {
    strictEqual(decodedOf("%ED%A0%80", true), "\uFFFD");
  });
  it("replaces a cut sequence at the end once and reads no further", () => {
    strictEqual(decodedOf("%E2%82", true), "\uFFFD");
    strictEqual(decodedOf("%F0%9F%98", true), "\uFFFD");
  });
  it("replaces an overlong sequence byte by byte", () => {
    strictEqual(decodedOf("%C0%AF", true), "\uFFFD\uFFFD");
  });
  it("replaces a stray byte and goes on", () => {
    strictEqual(decodedOf("%E2%82%AC%FF", true), "€\uFFFD");
  });
  it("throws on a broken escape, as Java does", () => {
    throws(() => decodedOf("%2", true), URIError);
  });
});
