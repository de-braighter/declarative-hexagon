import {
  type ConsecutiveNumber,
  isNumbered,
  type JsonObject,
  memberOf,
  numberYearOf,
  type Resource,
  shownNumberOf,
} from "@de-braighter/hexagon-core";
import { withExactMember, withoutMember } from "./exact-member.ts";
import { missingDateProblemOf } from "./problem.ts";

/** A row of consecutive numbers: those of one property, or of one year of it. */
export interface NumberRow {
  readonly resource: Resource;
  readonly property: string;
  readonly number: ConsecutiveNumber;
  readonly year?: string;
}

/** Where the last number of each row is kept. Whoever calls it runs while no other write of the resource is under way. */
export interface Numbers {
  /** The last number of the row, or the highest that its items show where none was kept yet. */
  lastOf(row: NumberRow): Promise<number>;
  keep(row: NumberRow, last: number): Promise<void>;
}

/** An item about to be written with its numbers, and what has to be kept once it is. */
interface Numbered {
  readonly item: JsonObject;
  keep(): Promise<void>;
}

/**
 * The item with each number that it has to have in its state. One that it had before stays, whatever a caller or a
 * hook brings along, and no other value gets through.
 * @param before the item as it is stored, or undefined for a new one
 */
export const numberedOf = async (
  resource: Resource,
  given: JsonObject,
  before: JsonObject | undefined,
  numbers: Numbers,
): Promise<Numbered> => {
  const taken: (readonly [NumberRow, number])[] = [];
  let item = given;
  for (const [property, number] of resource.numbers) {
    const had = memberOf(before, property) ?? null;
    if (before !== undefined && had !== null) {
      item = withExactMember(item, property, had, { holder: before, key: property });
    } else if (isNumbered(resource, number, item)) {
      const row = rowOf(resource, property, number, item);
      const next = Math.max((await numbers.lastOf(row)) + 1, number.start);
      item = withNumber(item, row, next);
      taken.push([row, next]);
    } else {
      item = withoutMember(item, property);
    }
  }
  return {
    item,
    keep: async () => {
      for (const [row, last] of taken) {
        await numbers.keep(row, last);
      }
    },
  };
};

/**
 * The item as its event will look: with a number in each place where the store will give one. The use case checks its
 * event before the write, when nobody knows the number yet.
 */
export const numberedForCheckOf = (resource: Resource, item: JsonObject): JsonObject =>
  [...resource.numbers]
    .filter(
      ([property, number]) =>
        (memberOf(item, property) ?? null) === null && isNumbered(resource, number, item),
    )
    .reduce(
      (numbered, [property, number]) =>
        withNumber(numbered, rowOf(resource, property, number, item), number.start),
      item,
    );

const rowOf = (
  resource: Resource,
  property: string,
  number: ConsecutiveNumber,
  item: JsonObject,
): NumberRow => {
  if (number.date === undefined) {
    return { resource, property, number };
  }
  const year = numberYearOf(number.date, item);
  if (year === undefined) {
    throw missingDateProblemOf(number.date, property);
  }
  return { resource, property, number, year };
};

const withNumber = (item: JsonObject, { property, number, year }: NumberRow, count: number): JsonObject =>
  withExactMember(
    item,
    property,
    number.form === undefined ? count : shownNumberOf(number.form, count, year),
  );
