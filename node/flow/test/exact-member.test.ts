import assert from "node:assert/strict";
import { describe, it } from "node:test";
import { isObject } from "@de-braighter/hexagon-core";
import { jsonOfText, textOfJson } from "../src/exact-json.ts";
import { withExactMember } from "../src/exact-member.ts";

describe("withExactMember", () => {
  it("drops the digits of the number it replaces, also where both are one double", () => {
    const item = jsonOfText('{"count":9007199254740993,"other":9007199254740993}');
    assert.ok(isObject(item));
    const changed = withExactMember(item, "count", 9007199254740992);
    assert.equal(textOfJson(changed), '{"count":9007199254740992,"other":9007199254740993}');
  });
});
