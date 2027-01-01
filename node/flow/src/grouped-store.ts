import {
  type GroupKey,
  type Groups,
  isObject,
  type JsonObject,
  jsonOfText,
  numberTextAt,
  Period,
  plainTextOf,
  type Resource,
  textAt,
  textOfJson,
} from "@de-braighter/hexagon-core";
import { columnValueAt } from "./column-order.ts";
import { answerIn, fittingOf } from "./memory-answers.ts";
import { listedPageOf } from "./memory-list.ts";
import type { Store } from "./store.ts";

const MONTHS_OF_A_QUARTER = 3;
/** The end of the year and of the month in a date such as 2026-05-31. */
const YEAR_END = 4;
const MONTH_START = 5;
const MONTH_END = 7;

/** The items of one group, with the JSON texts that they have in common, by the property of the group. */
interface Group {
  readonly keyTexts: ReadonlyMap<string, string | undefined>;
  readonly items: JsonObject[];
}

/** The store of a resource whose items are groups of others, which it makes anew at each read. Nobody writes them. */
export const groupedStoreOf = (
  resource: Resource,
  groups: Groups,
  itemsOf: () => readonly JsonObject[],
): Store => {
  const grouped = (): readonly JsonObject[] => groupItemsOf(resource, groups, itemsOf());
  const refuse = async (): Promise<never> => {
    throw new Error(`${resource.path}: nobody writes a group`);
  };
  return {
    list: async ({ parameters }) => listedPageOf(resource, grouped(), parameters),
    read: async (id) => {
      const item = grouped().find((one) => textAt(one, "id") === id);
      return item === undefined ? undefined : { item };
    },
    create: refuse,
    update: refuse,
    delete: refuse,
    snapshotOf: refuse,
  };
};

const groupItemsOf = (
  resource: Resource,
  { by, totals }: Groups,
  items: readonly JsonObject[],
): readonly JsonObject[] => {
  const questions = [...totals].map(([name, total]) => [name, total.questionOf({})] as const);
  // All totals ask with the same conditions, so the first one says which items there are.
  const [first] = questions;
  const fitting = first === undefined ? items : fittingOf(items, first[1]);
  const groupsById = new Map<string, Group>();
  for (const item of fitting) {
    const keyTexts = new Map([...by].map(([name, key]) => [name, keyTextOf(item, key)]));
    const id = idOf([...keyTexts.values()]);
    const group = groupsById.get(id) ?? { keyTexts, items: [] };
    group.items.push(item);
    groupsById.set(id, group);
  }
  return [...groupsById].map(([id, group]) => {
    const textsByName = new Map<string, string | undefined>([["id", textOfJson(id)], ...group.keyTexts]);
    for (const [name, question] of questions) {
      textsByName.set(name, answerIn(group.items, question));
    }
    return itemOfTexts(resource, textsByName);
  });
};

/** An item in the order of its contract, as it would come from a table. */
const itemOfTexts = (
  resource: Resource,
  textsByName: ReadonlyMap<string, string | undefined>,
): JsonObject => {
  const members = [...resource.properties.keys()].flatMap((name) => {
    const text = textsByName.get(name);
    return text === undefined ? [] : [`${textOfJson(name)}:${text}`];
  });
  const item = jsonOfText(`{${members.join(",")}}`, false);
  if (!isObject(item)) {
    throw new Error("An item is an object");
  }
  return item;
};

/** The JSON text of what an item has in common with its group, or nothing where it has no value. */
const keyTextOf = (item: JsonObject, { property, period }: GroupKey): string | undefined => {
  const { value, holder, key } = columnValueAt(item, property);
  if (value === null) {
    return undefined;
  }
  if (typeof value === "number") {
    return plainTextOf(numberTextAt(holder, key, value));
  }
  return textOfJson(period === undefined ? value : periodOf(period, String(value)));
};

/** The period of a date: 2026, 2026-Q2 or 2026-05. */
const periodOf = (period: Period, date: string): string => {
  const year = date.slice(0, YEAR_END);
  const quarter = Math.ceil(Number(date.slice(MONTH_START, MONTH_END)) / MONTHS_OF_A_QUARTER);
  const texts: Readonly<Record<Period, string>> = {
    [Period.year]: year,
    [Period.quarter]: `${year}-Q${quarter}`,
    [Period.month]: date.slice(0, MONTH_END),
  };
  return texts[period];
};

/** One id for one group: its values with a bar between them. A tilde alone stands for no value. */
const idOf = (keyTexts: readonly (string | undefined)[]): string =>
  keyTexts.map((text) => (text === undefined ? "~" : escapedOf(plainOf(text)))).join("|");

const plainOf = (text: string): string => String(text.startsWith('"') ? JSON.parse(text) : text);

const escapedOf = (text: string): string => text.replaceAll("~", "~0").replaceAll("|", "~1");
