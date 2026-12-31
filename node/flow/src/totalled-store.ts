import { type JsonObject, jsonOfText, memberOf, type Resource, textOfJson } from "@de-braighter/hexagon-core";
import type { Ask } from "./asked.ts";
import { withExactMember, withoutMember } from "./exact-member.ts";
import type { Store } from "./store.ts";

/** The store of a resource whose items show totals of others. It keeps none of them, and asks for them at each read. */
export const totalledStoreOf = (resource: Resource, store: Store, ask: Ask): Store => {
  if (resource.totals.size === 0) {
    return store;
  }
  const totalled = (item: JsonObject): Promise<JsonObject> => withTotals(resource, item, ask);
  const stored = (item: JsonObject): JsonObject => [...resource.totals.keys()].reduce(withoutMember, item);
  return {
    ...store,
    list: async (query, person) => {
      const page = await store.list(query, person);
      const items: JsonObject[] = [];
      for (const item of page.items) {
        items.push(await totalled(item));
      }
      return { ...page, items };
    },
    create: async (item, person, asked) => totalled(await store.create(stored(item), person, asked)),
    read: async (id, person) => {
      const found = await store.read(id, person);
      return found === undefined ? undefined : { ...found, item: await totalled(found.item) };
    },
    update: async (item, condition, person) => {
      const { unchanged } = condition;
      // A total may have changed since the use case has read it. That is no reason to refuse the write.
      const kept = unchanged === undefined ? condition : { ...condition, unchanged: stored(unchanged) };
      const written = await store.update(stored(item), kept, person);
      return written === undefined ? undefined : totalled(written);
    },
    snapshotOf: async (id, person) => {
      const found = await store.snapshotOf(id, person);
      return found === undefined ? undefined : { ...found, item: await totalled(found.item) };
    },
  };
};

const withTotals = async (resource: Resource, item: JsonObject, ask: Ask): Promise<JsonObject> => {
  let shown = item;
  for (const [name, { questionOf }] of resource.totals) {
    const answer = await ask(questionOf(item));
    const holder = jsonOfText(`{${textOfJson(name)}:${answer ?? null}}`, false) as JsonObject;
    shown = withExactMember(shown, name, memberOf(holder, name) ?? null, { holder, key: name });
  }
  return shown;
};
