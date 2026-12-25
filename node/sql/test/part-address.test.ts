import assert from "node:assert/strict";
import { describe, it } from "node:test";
import { postgresAddressOf, withSchemaOf } from "../src/address.ts";

const ADDRESS = postgresAddressOf("jdbc:postgresql://localhost/hexagon?currentSchema=Other");

describe("withSchemaOf", () => {
  it("names the schema of a part in quotes, so PostgreSQL keeps it exactly", () => {
    assert.equal(withSchemaOf(ADDRESS, "Test-a").config.options, '-c search_path="Test-a"');
  });

  it("doubles a quote inside the name", () => {
    assert.equal(withSchemaOf(ADDRESS, 'a"b').config.options, '-c search_path="a""b"');
  });

  it("escapes white space and a backslash, at which PostgreSQL splits the options of a start", () => {
    assert.equal(withSchemaOf(ADDRESS, "a b\tc\\d").config.options, '-c search_path="a\\ b\\\tc\\\\d"');
  });

  it("keeps the rest of the address", () => {
    const part = withSchemaOf(ADDRESS, "x");
    assert.equal(part.config.host, "localhost");
    assert.equal(part.config.database, "hexagon");
    assert.equal(part.sslMode, ADDRESS.sslMode);
  });
});
