import {
  fileLinksOf,
  historiesOf,
  type ItemReference,
  itemReferencesOf,
  type JsonObject,
  type Resource,
  textAt,
} from "@de-braighter/hexagon-core";
import type { Ask, Asked } from "./asked.ts";
import { ChangeWord, historiesTellerOf, type TellHistories } from "./history.ts";
import { type Numbers, numberedOf } from "./numbering.ts";
import type { Person } from "./person.ts";
import { conflictProblemOf, missingItemsProblemOf } from "./problem.ts";
import type { Store } from "./store.ts";
import { changedPropertiesOf } from "./unchanged.ts";

/** What a store asks of the others that its resource refers to, or that refer to it. */
export interface Neighbours {
  /** Runs the work in one transaction, in which no other write of the related resources is under way. */
  alone<Answer>(work: () => Promise<Answer>): Promise<Answer>;
  /** Runs the work, which writes items of the resource of this path, as `alone` does, and stores nothing of it if it fails. */
  transact<Answer>(path: string, work: () => Promise<Answer>): Promise<Answer>;
  /** Whether the resource of this path has an item with this id. */
  has(path: string, id: string): Promise<boolean>;
  /** Whether an item of the resource that refers names this id. An item that names only itself does not count. */
  isNamed(reference: ItemReference, id: string): Promise<boolean>;
  /** The answer to a question of a rule, or nothing if a reference names no item. */
  readonly ask: Ask;
  readonly numbers: Numbers;
  /** Removes each item of the resource that refers whose property names this id, as its own store removes it. */
  removeNaming(reference: ItemReference, id: string, person: Person | undefined): Promise<void>;
  /** Stores a new entry in the history of this path, as part of the work under way. */
  add(path: string, entry: JsonObject): Promise<void>;
}

/** The references of a resource to others, and those of others to it. */
interface Related {
  readonly outgoing: readonly ItemReference[];
  readonly incoming: readonly ItemReference[];
  readonly histories: readonly Resource[];
  /** The links of the files that lie at the items of this resource. */
  readonly files: readonly ItemReference[];
}

/**
 * The store of a resource, which writes a reference only to an item that is there, and removes no item that another
 * one names. It gives the consecutive numbers and tells the histories of each change too. A resource without any of it
 * keeps its store as it is.
 * @param resources all those of the file
 * @param isRelated whether a rule asks other items, or the rule of another resource asks those of this one, or whether the
 *   resource has references, consecutive numbers or a history
 */
export const relatedStoreOf = (
  resource: Resource,
  store: Store,
  resources: ReadonlyMap<string, Resource>,
  neighbours: Neighbours,
  isRelated: boolean,
): Store => {
  if (!isRelated) {
    return store;
  }
  const { path } = resource;
  const references = itemReferencesOf(resources);
  const links = fileLinksOf(resources);
  const related = {
    outgoing: [...references, ...links].filter(({ from }) => from === path),
    incoming: references.filter(({ to }) => to === path),
    histories: historiesOf(resources, path),
    files: links.filter(({ to }) => to === path),
  };
  return guardedStoreOf(resource, store, related, neighbours);
};

const guardedStoreOf = (
  resource: Resource,
  store: Store,
  related: Related,
  neighbours: Neighbours,
): Store => {
  const { outgoing, histories } = related;
  const tell: TellHistories = historiesTellerOf(resource, histories, neighbours.add);
  return {
    list: (query, person) => store.list(query, person),
    read: (id, person) => store.read(id, person),
    snapshotOf: (id, person) => store.snapshotOf(id, person),
    create: (item, person, asked) =>
      neighbours.alone(async () => {
        await requireSameAnswers(asked, neighbours);
        await requireNamed(item, outgoing, neighbours);
        const numbered = await numberedOf(resource, item, undefined, neighbours.numbers);
        const created = await store.create(numbered.item, person);
        await numbered.keep();
        await tell({ what: ChangeWord.create, after: created, person });
        return created;
      }),
    update: (item, condition, person) =>
      neighbours.alone(async () => {
        await requireSameAnswers(condition.asked, neighbours);
        const before = await store.read(textAt(item, "id"), person);
        if (before !== undefined) {
          // What an item named before stays: nobody could change an older item otherwise.
          const changed = changedPropertiesOf(before.item, item);
          const changedReferences = outgoing.filter(({ property }) => changed.includes(property));
          await requireNamed(item, changedReferences, neighbours);
        }
        const numbered = await numberedOf(resource, item, before?.item, neighbours.numbers);
        const updated = await store.update(numbered.item, condition, person);
        if (updated !== undefined) {
          await numbered.keep();
          const what = condition.action ?? ChangeWord.update;
          await tell({ what, before: before?.item, after: updated, person });
        }
        return updated;
      }),
    delete: deletionOf(resource, store, related, neighbours, tell),
    ask: neighbours.ask,
    transact: (work) => neighbours.transact(resource.path, work),
    ...unguardedOf(store),
  };
};

/** Removes an item that nothing names. Its files go with it, or the item stays too. */
const deletionOf =
  (
    { path }: Resource,
    store: Store,
    { incoming, histories, files }: Related,
    neighbours: Neighbours,
    tell: TellHistories,
  ): Store["delete"] =>
  (id, expected, person) =>
    neighbours.transact(path, async () => {
      await requireUnnamed(id, incoming, neighbours);
      const before = histories.length === 0 ? undefined : (await store.read(id, person))?.item;
      await store.delete(id, expected, person);
      await (before === undefined ? undefined : tell({ what: ChangeWord.delete, before, person }));
      for (const link of files) {
        await neighbours.removeNaming(link, id, person);
      }
    });

/** What no other resource has a say in. */
const unguardedOf = ({ contentOf, findDue }: Store): Pick<Store, "contentOf" | "findDue"> => ({
  ...(contentOf === undefined ? {} : { contentOf }),
  ...(findDue === undefined ? {} : { findDue }),
});

/** Ends the write if a rule would be told something else now, so that nothing is stored on what is no longer true. */
const requireSameAnswers = async (
  asked: readonly Asked[] | undefined,
  neighbours: Neighbours,
): Promise<void> => {
  for (const { question, answer } of asked ?? []) {
    if ((await neighbours.ask(question)) !== answer) {
      throw conflictProblemOf("What a rule has read of other items changed before the write");
    }
  }
};

/** Ends the removal of an item that another one still names. */
const requireUnnamed = async (
  id: string,
  references: readonly ItemReference[],
  neighbours: Neighbours,
): Promise<void> => {
  for (const reference of references) {
    if (await neighbours.isNamed(reference, id)) {
      throw conflictProblemOf(`An item of ${reference.from} still names this one`);
    }
  }
};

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
