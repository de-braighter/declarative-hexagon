import assert from "node:assert/strict";
import { describe, it } from "node:test";
import { fileURLToPath } from "node:url";
import { applicationOf, type JsonObject, type Resource } from "@de-braighter/hexagon-core";
import { diskFileOf } from "@de-braighter/hexagon-files";
import { memoryStoreOf } from "../src/memory-store.ts";
import type { Store, UpdateCondition } from "../src/store.ts";
import { useCasesOf } from "../src/use-cases.ts";

const TASKS = fileURLToPath(new URL("../../../example/tasks/weave.yaml", import.meta.url));

const tasksOf = (): Resource => {
  const resource = applicationOf(diskFileOf(TASKS), "", [], undefined).declarations.resources.get("/tasks");
  assert.ok(resource);
  return resource;
};

const EXPECTING_ANOTHER = { expected: { revisions: ["another"], isAny: false } };

describe("the ports of a use case", () => {
  it("answer an action with the item, while the store sees an update and what it builds on", async () => {
    const resource = tasksOf();
    const conditions: UpdateCondition[] = [];
    const memory = memoryStoreOf(resource);
    const store: Store = {
      ...memory,
      update: (item, condition) => {
        conditions.push(condition);
        return memory.update(item, condition);
      },
    };
    const useCases = useCasesOf(resource, store);
    await useCases.create({
      item: { id: "1", title: "First" },
      person: { id: "ann", name: "Ann", has: () => false },
    });
    const [finish] = [...resource.operations.values()].filter((operation) => operation.isAction);
    assert.ok(finish);
    assert.ok(useCases.act);
    const finished = await useCases.act({ operation: finish, id: "1" });
    assert.equal(finished.status, "done");
    const [condition] = conditions;
    assert.equal(condition?.unchanged?.status, "open");
    assert.equal(condition !== undefined && "person" in condition, false);
  });
});

describe("a store of its own", () => {
  it("keeps the items that the requests bring", async () => {
    const itemsById = new Map<string, JsonObject>();
    const store: Store = {
      list: async () => ({ items: [...itemsById.values()], total: itemsById.size }),
      create: async (item) => {
        itemsById.set(String(item.id), item);
        return item;
      },
      read: async (id) => {
        const item = itemsById.get(id);
        return item === undefined ? undefined : { item };
      },
      update: async (item) => item,
      delete: async (id) => void itemsById.delete(id),
      snapshotOf: async () => undefined,
    };
    const useCases = useCasesOf(tasksOf(), store);
    await useCases.create({ item: { id: "1", title: "First" } });
    assert.equal((await useCases.read({ id: "1" })).item.title, "First");
    assert.equal((await useCases.delete({ id: "1" })).title, "First");
    assert.deepEqual(await useCases.list({ parameters: {} }), { items: [], total: 0 });
  });
  it("ends an update of a version that the caller does not know", async () => {
    const store = memoryStoreOf(tasksOf());
    await store.create({ id: "1", title: "First" });
    await assert.rejects(
      store.update({ id: "1", title: "Second" }, EXPECTING_ANOTHER),
      /changed since it was read/,
    );
  });
});
