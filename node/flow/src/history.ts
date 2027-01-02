import { randomBytes } from "node:crypto";
import {
  HistoryWord,
  type Json,
  type JsonObject,
  memberOf,
  objectOfMembers,
  type Resource,
  textAt,
} from "@de-braighter/hexagon-core";
import { withExactMember } from "./exact-member.ts";
import type { Person } from "./person.ts";
import { storedItemOf } from "./stored-item.ts";
import { changedPropertiesOf } from "./unchanged.ts";

/** What an entry calls a change that no action has made. */
export const ChangeWord = { create: "create", update: "update", delete: "delete" } as const;
export type ChangeWord = (typeof ChangeWord)[keyof typeof ChangeWord];

/** One change of an item. */
export interface ItemChange {
  /** One of the words above, or the name of the action, such as approve. */
  readonly what: string;
  /** The item before the change; absent for a new one. */
  readonly before?: JsonObject | undefined;
  /** The item after the change; absent for one that is gone. */
  readonly after?: JsonObject | undefined;
  readonly person?: Person | undefined;
}

/** Tells the histories of a resource of a change of one of its items. */
export type TellHistories = (change: ItemChange) => Promise<void>;

/**
 * Tells of each change in an entry of every history, or of nothing where an update has changed nothing.
 * @param histories the resources that tell of the changes of this one
 * @param add stores an entry in the history of this path
 */
export const historiesTellerOf =
  (
    resource: Resource,
    histories: readonly Resource[],
    add: (path: string, entry: JsonObject) => Promise<void>,
  ): TellHistories =>
  async (change) => {
    const { before = NOTHING, after = NOTHING } = change;
    const [former, present] = [storedItemOf(resource, before), storedItemOf(resource, after)];
    const different = new Set(changedPropertiesOf(former, present));
    const changed = [...resource.columns.keys()].filter((name) => name !== "id" && different.has(name));
    if (change.before !== undefined && change.after !== undefined && changed.length === 0) {
      return;
    }
    const item = change.after === undefined ? former : present;
    for (const history of histories) {
      await add(history.path, entryOf(history, change, item, change.after === undefined ? [] : changed));
    }
  };

const NOTHING: JsonObject = {};

const entryOf = (
  { history }: Resource,
  { what, person }: ItemChange,
  item: JsonObject,
  changed: readonly string[],
): JsonObject => {
  const now = nextMoment();
  const valuesByWord: Readonly<Record<HistoryWord, Json | undefined>> = {
    [HistoryWord.item]: textAt(item, "id"),
    [HistoryWord.at]: new Date(now.time).toISOString(),
    [HistoryWord.what]: what,
    [HistoryWord.by]: person?.id,
    [HistoryWord.name]: person?.name,
    [HistoryWord.changed]: changed,
  };
  const said = [...(history?.properties ?? [])].flatMap(([word, property]) => {
    const value = valuesByWord[word];
    return value === undefined ? [] : [[property, value] as const];
  });
  return (history?.values ?? []).reduce(
    (entry, property) => {
      const value = memberOf(item, property);
      return value === undefined
        ? entry
        : withExactMember(entry, property, value, { holder: item, key: property });
    },
    objectOfMembers([["id", idOf(now)], ...said]),
  );
};

/** When an entry is made: the time in milliseconds, and its position among the entries of the same one. */
interface Moment {
  readonly time: number;
  readonly position: number;
}

/** How many positions the 12 bits of an id hold. */
const MOST_IN_ONE_MILLISECOND = 4096;

let last: Moment = { time: 0, position: 0 };

/** Later than every moment before it in this process, even if the clock has gone back. */
const nextMoment = (): Moment => {
  const time = Date.now();
  if (time > last.time) {
    last = { time, position: 0 };
  } else if (last.position + 1 < MOST_IN_ONE_MILLISECOND) {
    last = { time: last.time, position: last.position + 1 };
  } else {
    last = { time: last.time + 1, position: 0 };
  }
  return last;
};

/** The signs of a UUID of version 7: 12 for the time, 3 for the position, and those that are random. */
const TIME_SIGNS = 12;
const POSITION_SIGNS = 3;
const FIRST_GROUP = 8;
const HEX = 16;
const RANDOM_BYTES = 8;
const VARIANT = 0x80;
const WITHOUT_VARIANT = 0x3f;

/** A UUID of version 7. A list without an order of its own shows the entries by their ids, and so in the order of their time. */
const idOf = ({ time, position }: Moment): string => {
  const random = randomBytes(RANDOM_BYTES);
  random[0] = ((random[0] ?? 0) & WITHOUT_VARIANT) | VARIANT;
  const times = time.toString(HEX).padStart(TIME_SIGNS, "0");
  const positions = position.toString(HEX).padStart(POSITION_SIGNS, "0");
  const rest = random.toString("hex");
  return `${times.slice(0, FIRST_GROUP)}-${times.slice(FIRST_GROUP)}-7${positions}-${rest.slice(0, 4)}-${rest.slice(4)}`;
};
