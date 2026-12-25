import {
  isList,
  isObject,
  type Json,
  type JsonObject,
  membersOf,
  type Resource,
  SchemaType,
  typeOf,
  valueAt,
} from "@de-braighter/hexagon-core";
import { numberTextAt } from "@de-braighter/hexagon-flow";
import { sha256Of, writerStringOf } from "./fingerprint.ts";

/**
 * What the contract says inside each column of a list or an object, by table.column, as the Java build's Shapes
 * records it: the item schema of the column with each reference followed, as Jackson's JsonNode.toString writes it,
 * in SHA-256. An older version tells by it whether a list it rewrites as a whole would lose what it does not know.
 */
export const shapesOf = (resources: readonly Resource[]): ReadonlyMap<string, string> => {
  const shapes = new Map<string, string>();
  for (const resource of resources) {
    for (const [property, schema] of resource.properties) {
      if (isNested(typeOf(schema))) {
        const place = `${resource.table}.${resource.columns.get(property) ?? property}`;
        const shape = sha256Of(
          inlinedTextOf({ value: schema, holder: undefined, key: "" }, resource.schema, []),
        );
        const earlier = shapes.get(place);
        // Two resources that share a column each say something about it.
        shapes.set(place, earlier === undefined ? shape : sha256Of(`${earlier} ${shape}`));
      }
    }
  }
  return new Map([...shapes].sort(([one], [other]) => (one < other ? -1 : Number(one > other))));
};

const isNested = (type: string): boolean => type === SchemaType.array || type === SchemaType.object;

/** A value with the object or list that holds it, so that a decimal keeps the digits that the file wrote. */
interface Held {
  readonly value: Json;
  readonly holder: object | undefined;
  readonly key: string;
}

const REFERENCE_START = "#/";

/** The text of a schema with each reference replaced by what it leads to, except one that leads back into itself. */
const inlinedTextOf = (held: Held, root: JsonObject, following: readonly string[]): string => {
  const { value } = held;
  const reference = isObject(value) ? value.$ref : undefined;
  if (
    typeof reference === "string" &&
    reference.startsWith(REFERENCE_START) &&
    !following.includes(reference)
  ) {
    return inlinedTextOf(heldAt(root, reference.slice(1)), root, [...following, reference]);
  }
  if (isList(value)) {
    const elements = value.map(elementHeldIn(value));
    return `[${elements.map((element) => inlinedTextOf(element, root, following)).join(",")}]`;
  }
  if (isObject(value)) {
    const members = membersOf(value).map(memberHeldIn(value));
    return `{${members.map(([name, member]) => `${writerStringOf(name)}:${inlinedTextOf(member, root, following)}`).join(",")}}`;
  }
  if (typeof value === "number") {
    return held.holder === undefined ? String(value) : numberTextAt(held.holder, held.key, value);
  }
  return typeof value === "string" ? writerStringOf(value) : String(value);
};

const elementHeldIn =
  (list: readonly Json[]) =>
  (element: Json, position: number): Held => ({ value: element, holder: list, key: String(position) });

const memberHeldIn =
  (object: JsonObject) =>
  ([name, member]: readonly [string, Json]): readonly [string, Held] => [
    name,
    { value: member, holder: object, key: name },
  ];

/** The value at a JSON pointer with the value that holds it. The start refuses a reference that leads nowhere. */
const heldAt = (root: JsonObject, pointer: string): Held => {
  const last = pointer.lastIndexOf("/");
  const holder = valueAt(root, pointer.slice(0, last));
  const key = pointer
    .slice(last + 1)
    .replaceAll("~1", "/")
    .replaceAll("~0", "~");
  return {
    value: valueAt(root, pointer) ?? null,
    holder: isObject(holder) || isList(holder) ? holder : undefined,
    key,
  };
};
