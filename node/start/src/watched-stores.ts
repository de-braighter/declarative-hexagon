import { randomUUID } from "node:crypto";
import { type JsonObject, type Resource, textAt } from "@de-braighter/hexagon-core";
import {
  type Audit,
  type AuditEntry,
  ChangeKind,
  changedPropertiesOf,
  type Person,
  type Store,
} from "@de-braighter/hexagon-flow";
import { callUnderWay } from "./calls-under-way.ts";
import { withoutSecrets } from "./secrets.ts";

/** The resource of a store: the part that it belongs to, "" for the application itself, and its path there. */
export interface PlaceOfStore {
  readonly part: string;
  readonly resource: string;
}

/** The store, which keeps an entry of each change with it. */
export const auditedStoreOf = (store: Store, place: PlaceOfStore, audit: Audit): Store => ({
  ...behindOf(store),
  list: (query, person) => store.list(query, person),
  read: (id, person) => store.read(id, person),
  snapshotOf: (id, person) => store.snapshotOf(id, person),
  create: (item, person, asked) =>
    audit.transact(async () => {
      const created = await store.create(item, person, asked);
      const change = { kind: ChangeKind.create, itemId: textAt(created, "id") };
      await audit.keep(
        entryOf({ ...place, ...change, properties: changedPropertiesOf({}, created) }, person),
      );
      return created;
    }),
  update: (item, condition, person) =>
    audit.transact(async () => {
      const itemId = textAt(item, "id");
      const before = await store.read(itemId, person);
      const updated = await store.update(item, condition, person);
      if (updated !== undefined) {
        const properties = changedPropertiesOf(before?.item ?? {}, updated);
        await audit.keep(entryOf({ ...place, kind: ChangeKind.update, itemId, properties }, person));
      }
      return updated;
    }),
  delete: (id, expected, person) =>
    audit.transact(async () => {
      await store.delete(id, expected, person);
      await audit.keep(entryOf({ ...place, kind: ChangeKind.delete, itemId: id, properties: [] }, person));
    }),
});

/** The rules, what is due and the changes of several items ask the store below. Without this, none of them could in an application that somebody watches. */
const behindOf = ({
  ask,
  contentOf,
  findDue,
  transact,
}: Store): Pick<Store, "ask" | "contentOf" | "findDue" | "transact"> => ({
  ...(ask === undefined ? {} : { ask }),
  ...(contentOf === undefined ? {} : { contentOf }),
  ...(findDue === undefined ? {} : { findDue }),
  ...(transact === undefined ? {} : { transact }),
});

const entryOf = (
  change: Pick<AuditEntry, "kind" | "part" | "resource" | "itemId" | "properties">,
  person: Person | undefined,
): AuditEntry => {
  const { id: callId, operation } = callUnderWay() ?? {};
  return {
    id: randomUUID(),
    at: new Date().toISOString(),
    ...change,
    ...(person === undefined ? {} : { person: { id: person.id, name: person.name } }),
    ...(callId === undefined ? {} : { callId }),
    ...(operation === undefined ? {} : { operation }),
  };
};

/** The store, which notes at the call under way what this one has found. */
export const notingStoreOf = (store: Store, part: string, resource: Resource): Store => {
  const note = (item: JsonObject, revision?: string): void =>
    callUnderWay()?.found.note(part, resource.path, { item: withoutSecrets(resource, item), revision });
  return {
    ...behindOf(store),
    list: async (query, person) => {
      const page = await store.list(query, person);
      for (const item of page.items) {
        note(item);
      }
      return page;
    },
    read: async (id, person) => {
      const found = await store.read(id, person);
      if (found !== undefined) {
        note(found.item, found.revision);
      }
      return found;
    },
    snapshotOf: async (id, person) => {
      const found = await store.snapshotOf(id, person);
      if (found !== undefined) {
        note(found.item, found.revision);
      }
      return found;
    },
    create: async (item, person, asked) => {
      const created = await store.create(item, person, asked);
      callUnderWay()?.found.noteNew(part, resource.path, created);
      return created;
    },
    update: (item, condition, person) => store.update(item, condition, person),
    delete: (id, expected, person) => store.delete(id, expected, person),
  };
};
