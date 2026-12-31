import { type ItemReference, type JsonObject, type Resource, textAt } from "@de-braighter/hexagon-core";
import { conflictProblemOf, missingItemsProblemOf } from "./problem.ts";
import type { Store } from "./store.ts";
import { changedPropertiesOf } from "./unchanged.ts";

/** What a store asks of the others that its resource refers to, or that refer to it. */
export interface Neighbours {
  /** Runs the work in one transaction, in which no other write of the related resources is under way. */
  alone<Answer>(work: () => Promise<Answer>): Promise<Answer>;
  /** Whether the resource of this path has an item with this id. */
  has(path: string, id: string): Promise<boolean>;
  /** Whether an item of the resource that refers names this id. An item that names only itself does not count. */
  isNamed(reference: ItemReference, id: string): Promise<boolean>;
}

/** The references of a resource to others, and those of others to it. */
interface Related {
  readonly outgoing: readonly ItemReference[];
  readonly incoming: readonly ItemReference[];
}

/**
 * The store of a resource, which writes a reference only to an item that is there, and removes no item that another
 * one names. A resource without references keeps its store as it is.
 * @param references every reference between the resources of the file
 */
export const relatedStoreOf = (
  resource: Resource,
  store: Store,
  references: readonly ItemReference[],
  neighbours: Neighbours,
): Store => {
  const outgoing = references.filter(({ from }) => from === resource.path);
  const incoming = references.filter(({ to }) => to === resource.path);
  return outgoing.length + incoming.length === 0
    ? store
    : guardedStoreOf(store, { outgoing, incoming }, neighbours);
};

const guardedStoreOf = (store: Store, { outgoing, incoming }: Related, neighbours: Neighbours): Store => ({
  list: (query, person) => store.list(query, person),
  read: (id, person) => store.read(id, person),
  snapshotOf: (id, person) => store.snapshotOf(id, person),
  create: (item, person) =>
    neighbours.alone(async () => {
      await requireNamed(item, outgoing, neighbours);
      return store.create(item, person);
    }),
  update: (item, condition, person) =>
    neighbours.alone(async () => {
      const before = await store.read(textAt(item, "id"), person);
      if (before !== undefined) {
        // What an item named before stays: nobody could change an older item otherwise.
        const changed = changedPropertiesOf(before.item, item);
        const changedReferences = outgoing.filter(({ property }) => changed.includes(property));
        await requireNamed(item, changedReferences, neighbours);
      }
      return store.update(item, condition, person);
    }),
  delete: (id, expected, person) =>
    neighbours.alone(async () => {
      for (const reference of incoming) {
        if (await neighbours.isNamed(reference, id)) {
          throw conflictProblemOf(`An item of ${reference.from} still names this one`);
        }
      }
      return store.delete(id, expected, person);
    }),
});

/** Ends the write if a reference names an item that is not there, and says so for each of them. */
const requireNamed = async (
  item: JsonObject,
  references: readonly ItemReference[],
  neighbours: Neighbours,
): Promise<void> => {
  const missing: ItemReference[] = [];
  for (const reference of references) {
    const isSet = (item[reference.property] ?? null) !== null;
    if (isSet && !(await neighbours.has(reference.to, textAt(item, reference.property)))) {
      missing.push(reference);
    }
  }
  if (missing.length > 0) {
    throw missingItemsProblemOf(missing);
  }
};
