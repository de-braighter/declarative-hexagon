import assert from "node:assert/strict";
import { describe, it } from "node:test";
import { fileURLToPath } from "node:url";
import { applicationOf, type JsonObject, type Resource } from "@de-braighter/hexagon-core";
import { diskFileOf } from "@de-braighter/hexagon-files";
import { memoryStoreOf } from "../src/memory-store.ts";
import type { Person } from "../src/person.ts";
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

/** The memory store, which notes the name of each function that it is asked for, with the person's id. */
const notingStoreOf = (resource: Resource, asked: string[]): Store => {
  const memory = memoryStoreOf(resource);
  const note = (name: string, person: Person | undefined) => asked.push(`${name} for ${person?.id}`);
  return {
    list: (query, person) => {
      note("list", person);
      return memory.list(query);
    },
    create: (item, person) => {
      note("create", person);
      return memory.create(item);
    },
    read: (id, person) => {
      note("read", person);
      return memory.read(id);
    },
    update: (item, condition, person) => {
      note("update", person);
      return memory.update(item, condition);
    },
    delete: (id, expected, person) => {
      note("delete", person);
      return memory.delete(id, expected);
    },
    snapshotOf: async (id, person) => {
      note("snapshotOf", person);
      const found = await memory.read(id);
      return found === undefined ? undefined : { item: found.item, revision: "1" };
    },
  };
};

describe("the person at a store", () => {
  it("comes with each function, also in the reads and writes that a call makes inside", async () => {
    const resource = tasksOf();
    const asked: string[] = [];
    const useCases = useCasesOf(resource, notingStoreOf(resource, asked));
    const person: Person = { id: "ann", name: "Ann", has: () => false };
    const [finish] = [...resource.operations.values()].filter((operation) => operation.isAction);
    assert.ok(finish);
    assert.ok(useCases.act);
    const expected = { revisions: ["1"], isAny: false };
    await useCases.create({ item: { id: "1", title: "First" }, person });
    await useCases.read({ id: "1", person });
    await useCases.act({ operation: finish, id: "1", person });
    await useCases.list({ parameters: {}, person });
    await assert.rejects(useCases.delete({ id: "1", person, expected }), /changed since it was read/);
    assert.deepEqual([...new Set(asked)].sort(), [
      "create for ann",
      "delete for ann",
      "list for ann",
      "read for ann",
      "snapshotOf for ann",
      "update for ann",
    ]);
  });
  it("is undefined if nobody is signed in", async () => {
    const resource = tasksOf();
    const asked: string[] = [];
    await useCasesOf(resource, notingStoreOf(resource, asked)).list({ parameters: {} });
    assert.deepEqual(asked, ["list for undefined"]);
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
