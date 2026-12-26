import { equal } from "node:assert/strict";
import { readFileSync } from "node:fs";
import { it } from "node:test";
import { addressProblemOf, consumerNameOf } from "../src/names.ts";

interface Names {
  readonly consumers: readonly { application: string; subscription: string; name: string }[];
  readonly addresses: readonly { address: string; carried: boolean }[];
}

// The names are a file of this repository, which the Java build checks the same way.
const NAMES = JSON.parse(
  readFileSync(new URL("../../../conformance/messages/names.json", import.meta.url), "utf8"),
) as Names;

it("names a receiver as every build does, so that an application goes on where it was", () => {
  for (const { application, subscription, name } of NAMES.consumers) {
    equal(consumerNameOf(application, subscription), name);
  }
});

it("takes the addresses that every build takes", () => {
  for (const { address, carried } of NAMES.addresses) {
    equal(addressProblemOf(address) === undefined, carried, address);
  }
});
