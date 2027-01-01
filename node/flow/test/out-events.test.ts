import assert from "node:assert/strict";
import { describe, it } from "node:test";
import { fileURLToPath } from "node:url";
import { applicationOf, type JsonObject, type Resource } from "@de-braighter/hexagon-core";
import { diskFileOf } from "@de-braighter/hexagon-files";
import { memoryStoreOf } from "../src/memory-store.ts";
import type { OutEvents } from "../src/out-events.ts";
import { useCasesOf } from "../src/use-cases.ts";

const TASKS = fileURLToPath(new URL("../../../example/tasks/weave.yaml", import.meta.url));

const tasksOf = (): Resource => {
  const resource = applicationOf(diskFileOf(TASKS), "", [], undefined).declarations.resources.get("/tasks");
  assert.ok(resource);
  return resource;
};

/** Events that note what the use case tells them, and refuse an item where `refuse` throws. */
const notingEvents = (notes: string[], refuse: (item: JsonObject) => void = () => undefined): OutEvents => ({
  check: (operation, item) => {
    notes.push(`check ${operation.name} ${item.status}`);
    refuse(item);
  },
  announce: async (operation, change) => {
    const item = await change();
    notes.push(`announce ${operation.name} ${item.status}`);
    return item;
  },
  together: (work) => work(),
});

describe("the events that a use case announces", () => {
  it("are checked with the prepared item before the store writes, and announced with the stored one", async () => {
    const notes: string[] = [];
    const resource = tasksOf();
    const useCases = useCasesOf(resource, memoryStoreOf(resource), new Map(), notingEvents(notes));
    await useCases.create({ item: { id: "1", title: "First" } });
    await useCases.delete({ id: "1" });
    assert.deepEqual(notes, [
      "check Create open",
      "announce Create open",
      "check Delete open",
      "announce Delete open",
    ]);
  });
  it("keep the store as it is where they refuse the item", async () => {
    const notes: string[] = [];
    const resource = tasksOf();
    const refusing = notingEvents(notes, () => {
      throw new Error("no such event");
    });
    const store = memoryStoreOf(resource);
    const useCases = useCasesOf(resource, store, new Map(), refusing);
    await assert.rejects(useCases.create({ item: { id: "1", title: "First" } }), /no such event/);
    assert.equal(await store.read("1"), undefined);
    assert.deepEqual(notes, ["check Create open"]);
  });
});
