import { strictEqual } from "node:assert/strict";
import { describe, it } from "node:test";
import { asciiDomainOf } from "../src/formats/idn.ts";

/** Domains with the ASCII form that Java's `IDN.toASCII` writes for them, or the domain itself where it throws. */
const ASCII_BY_DOMAIN: Readonly<Record<string, string>> = {
  "\u037A\u0301": "xn-- -vlb",
  "\u3002": ".",
  "b\u00fccher.de": "xn--bcher-kva.de",
  "\u0131.com": "xn--cfa.com",
  "a\u00adb.com": "ab.com",
  "\u05d0a.com": "\u05d0a.com",
  "xn--a\u00e9.com": "xn--a\u00e9.com",
  ["\u00e9".repeat(64)]: "\u00e9".repeat(64),
};

describe("asciiDomainOf", () => {
  it("writes each domain as Java's IDN does", () => {
    for (const [domain, ascii] of Object.entries(ASCII_BY_DOMAIN)) {
      strictEqual(asciiDomainOf(domain), ascii, JSON.stringify(domain));
    }
  });
});
