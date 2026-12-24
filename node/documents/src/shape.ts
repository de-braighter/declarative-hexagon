// The shape of a document's data, said without the data: what a host knows of it from a contract or
// from a query.
// A definition is judged against it when it is stored, so a path that the data will not hold is
// found before a print.

import { isRecord, refuseTooDeep } from "./record.ts";

/** A value: a text, a number, a truth value, or a day as `2026-12-21`. */
export const Kind = { text: "text", number: "number", boolean: "boolean", day: "day" } as const;
export type Kind = (typeof Kind)[keyof typeof Kind];
/** Nothing is known of this part: every path into it is taken, and no data can be made of it. */
export const OPEN = "any";
/** After the kind of a value that the data may leave out. */
const OPTIONAL = "?";
/**
 * A value by its kind, with `?` where the data may hold none, such as `number?`; an object by its
 * members;
 * a list by the shape of one row, in a list of one entry; or `any`.
 */
export type Shape = Kind | `${Kind}?` | typeof OPEN | { readonly [name: string]: Shape } | readonly [Shape];

const KINDS: readonly string[] = Object.values(Kind);
const SAMPLES: Record<Kind, unknown> = {
  text: "Text",
  number: 1,
  boolean: true,
  day: "2026-01-31",
};
export type ObjectShape = { readonly [name: string]: Shape };
export const isObjectShape = (shape: Shape): shape is ObjectShape =>
  typeof shape === "object" && !Array.isArray(shape);
const isList = (shape: Shape): shape is readonly [Shape] => Array.isArray(shape);
/** Whether the data may hold no value there. */
export const isOptional = (shape: Shape): boolean => typeof shape === "string" && shape.endsWith(OPTIONAL);
const kindOf = (shape: string) =>
  (shape.endsWith(OPTIONAL) ? shape.slice(0, -OPTIONAL.length) : shape) as Kind;

/** Reads a shape where it enters, such as from a file, and names the place of what is none. */
export function readShape(raw: unknown, where = "shape"): Shape {
  refuseTooDeep(raw, where);
  return shapeAt(raw, where);
}

function shapeAt(raw: unknown, where: string): Shape {
  if (raw === OPEN) {
    return OPEN;
  }
  if (typeof raw === "string" && KINDS.includes(kindOf(raw))) {
    return raw as Shape;
  }
  if (Array.isArray(raw)) {
    if (raw.length !== 1) {
      throw new Error(`${where}: a list is written as [row], with the shape of one row`);
    }
    return [shapeAt(raw[0], `${where}[]`)];
  }
  if (raw !== null && typeof raw === "object") {
    return Object.fromEntries(
      Object.entries(raw).map(([name, member]) => [name, shapeAt(member, `${where}.${name}`)]),
    );
  }
  throw new Error(
    `${where}: expected ${KINDS.join(", ")}, each with ? where the data may hold none, an object of members, [row] or ${OPEN}`,
  );
}

/** The shape of a member, or undefined where the shape names none. */
export function memberOf(shape: Shape, name: string): Shape | undefined {
  if (shape === OPEN) {
    return OPEN;
  }
  return isObjectShape(shape) && Object.hasOwn(shape, name) ? shape[name] : undefined;
}

/**
 * The shape that a row of the list is read in, or undefined where the shape is no list. A row that
 * is no object stands under `value`.
 */
export function rowOf(shape: Shape): Shape | undefined {
  if (shape === OPEN) {
    return OPEN;
  }
  if (!isList(shape)) {
    return undefined;
  }
  return isObjectShape(shape[0]) || shape[0] === OPEN ? shape[0] : { value: shape[0] };
}

/** Data of an object's shape, member by member. */
export function sampleOfObject(shape: ObjectShape, all: boolean): Record<string, unknown> {
  const sampleOfMember = ([name, member]: [string, Shape]): [string, unknown] => [
    name,
    sampleOf(member, all),
  ];
  return Object.fromEntries(Object.entries(shape).map(sampleOfMember));
}

/**
 * Whether the shape says of every part what it holds, so that data made of it stands for the real
 * data.
 */
export const isCertain = (shape: Shape): boolean =>
  shape !== OPEN &&
  (isList(shape) ? isCertain(shape[0]) : !isObjectShape(shape) || Object.values(shape).every(isCertain));

/**
 * Data of the shape. `all` holds every value and one row per list; otherwise only what the data
 * must hold, and no row.
 */
export function sampleOf(shape: Shape, all: boolean): unknown {
  if (isList(shape)) {
    return all ? [sampleOf(shape[0], all)] : [];
  }
  if (isObjectShape(shape)) {
    return sampleOfObject(shape, all);
  }
  return shape === OPEN || (!all && isOptional(shape)) ? null : SAMPLES[kindOf(shape)];
}

/** A member that the data left out, read as no value where the shape says that it may hold none. */
const completedMember = (value: unknown, member: Shape): unknown =>
  value === undefined && isOptional(member) ? null : completedBy(value, member);

/**
 * The data with every value that it may leave out written as no value, so that a path of the
 * shape is always in the data. Data that does not fit the shape is answered as it is.
 */
export function completedBy(data: unknown, shape: Shape): unknown {
  if (isList(shape)) {
    return Array.isArray(data) ? data.map((row) => completedBy(row, shape[0])) : data;
  }
  if (!isObjectShape(shape) || !isRecord(data)) {
    return data;
  }
  const completed = Object.entries(shape).map(([name, member]) => [
    name,
    completedMember(data[name], member),
  ]);
  return { ...data, ...Object.fromEntries(completed.filter(([, value]) => value !== undefined)) };
}
