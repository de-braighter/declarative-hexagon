import assert from "node:assert/strict";
import { describe, it } from "node:test";
import { fileURLToPath } from "node:url";
import { applicationOf, Operations, type Resource } from "@de-braighter/hexagon-core";
import { diskFileOf } from "@de-braighter/hexagon-files";
import { mayCall } from "../src/gate/access.ts";
import { type Gate, gateOf } from "../src/gate/gate.ts";
import type { CallInput } from "../src/gate/invoke.ts";
import type { ServedPlace } from "../src/gate/route.ts";
import { memoryStoreOf } from "../src/memory-store.ts";
import type { Person } from "../src/person.ts";
import type { Problem } from "../src/problem.ts";
import { useCasesOf } from "../src/use-cases.ts";

const resourceOf = (example: string, path: string): Resource => {
  const weave = fileURLToPath(new URL(`../../../example/${example}/weave.yaml`, import.meta.url));
  const resource = applicationOf(diskFileOf(weave), "", [], undefined).declarations.resources.get(path);
  assert.ok(resource);
  return resource;
};

const placeOf = (resource: Resource, parts: readonly [string, ServedPlace][] = []): ServedPlace => ({
  servedByPath: new Map([
    [resource.path, { resource, adapter: useCasesOf(resource, memoryStoreOf(resource)) }],
  ]),
  partsByPlace: new Map(parts),
});

/** Tasks for everybody, and expenses for whoever has a role, as a part at a place of its own. */
const wholeWithout = (...hiddenCalls: readonly string[]): Gate =>
  gateOf(
    placeOf(resourceOf("tasks", "/tasks"), [["/money", placeOf(resourceOf("expenses", "/expenses"))]]),
    new Set(hiddenCalls),
  );

const personWith = (...roles: readonly string[]): Person => ({
  id: "sam",
  name: "Sam",
  has: (role) => roles.includes(role),
});

const inputWith = (check: () => void): CallInput => ({
  check,
  isGiven: false,
  read: () => ({}),
  expectedTags: () => undefined,
});

const hasStatus =
  (status: number) =>
  (problem: Problem): boolean =>
    problem.status === status;

describe("the gate of an application", () => {
  it("offers what the application does not hide, a part's place included", () => {
    const gate = wholeWithout("GET /money/expenses");
    const methods = gate.offersAt("/money/expenses").offers.map((offer) => offer.operation.method);
    assert.deepEqual(methods, ["post"]);
    assert.equal(
      gate.offers.some(
        (offer) => offer.path === "/money/expenses" && offer.operation.name === Operations.list.name,
      ),
      false,
    );
    assert.equal(gate.offersAt("/money/expenses/7").id, "7");
  });
  it("answers as for a path nobody has where everything is hidden", () => {
    const gate = wholeWithout("GET /money/expenses", "POST /money/expenses");
    assert.throws(() => gate.offersAt("/money/expenses"), hasStatus(404));
    assert.throws(() => gate.offersAt("/expenses"), hasStatus(404));
  });
  it("asks for the role before it looks at the input, in a part too", async () => {
    const gate = wholeWithout();
    const offer = gate
      .offersAt("/money/expenses")
      .offers.find((one) => one.operation.name === Operations.list.name);
    assert.ok(offer);
    const unread = inputWith(() => assert.fail("The input was looked at"));
    await assert.rejects(gate.call(offer, unread, undefined), hasStatus(401));
    await assert.rejects(gate.call(offer, unread, personWith("GUEST")), hasStatus(403));
    assert.equal(mayCall(offer, personWith("STAFF")), true);
    const outcome = await gate.call(
      offer,
      inputWith(() => undefined),
      personWith("STAFF"),
    );
    assert.deepEqual(outcome.answer, []);
  });
  it("names every resource to a person, also one where the person may do nothing", () => {
    const allowed = wholeWithout().allowedByPath(undefined);
    assert.deepEqual([...allowed.keys()], ["/money/expenses", "/tasks"]);
    assert.deepEqual(allowed.get("/money/expenses"), []);
  });
});
