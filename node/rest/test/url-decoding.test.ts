import { strictEqual, throws } from "node:assert/strict";
import { describe, it } from "node:test";
import { textOfEscapes } from "../src/url-decoding.ts";

describe("textOfEscapes decodes as java.net.URLDecoder does", () => {
  it("reads a plus as a space only in a form", () => {
    strictEqual(textOfEscapes("a+b", true), "a b");
    strictEqual(textOfEscapes("a+b", false), "a+b");
  });
  it("reads a run of escapes as UTF-8", () => {
    strictEqual(textOfEscapes("%E2%82%AC", true), "€");
  });
  it("replaces an encoded surrogate once", () => {
    strictEqual(textOfEscapes("%ED%A0%80", true), "\uFFFD");
  });
  it("replaces a cut sequence at the end once and reads no further", () => {
    strictEqual(textOfEscapes("%E2%82", true), "\uFFFD");
    strictEqual(textOfEscapes("%F0%9F%98", true), "\uFFFD");
  });
  it("replaces an overlong sequence byte by byte", () => {
    strictEqual(textOfEscapes("%C0%AF", true), "\uFFFD\uFFFD");
  });
  it("replaces a stray byte and goes on", () => {
    strictEqual(textOfEscapes("%E2%82%AC%FF", true), "€\uFFFD");
  });
  it("throws on a broken escape, as Java does", () => {
    throws(() => textOfEscapes("%2", true), URIError);
  });
});
