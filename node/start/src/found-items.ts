import { isObject, type JsonObject, jsonOfText, textOfJson } from "@de-braighter/hexagon-core";
import type { StoredItem } from "@de-braighter/hexagon-flow";

/** An item as a call has found it, before it changed anything. */
export interface FoundItem {
  /** The part whose item it is, "" for the application itself. */
  readonly part: string;
  /** The path of the resource inside of its part. */
  readonly resource: string;
  readonly item: JsonObject;
  readonly revision?: string;
}

/** The items that a call has found. What it has written itself is not among them. */
export class FoundItems {
  readonly #byName = new Map<string, FoundItem | undefined>();

  /** Notes an item that was read, unless the call has met it before. */
  note(part: string, resource: string, { item, revision }: StoredItem): void {
    const name = nameOf(part, resource, item.id);
    if (!this.#byName.has(name)) {
      const kept = { part, resource, item: copyOf(item) };
      this.#byName.set(name, revision === undefined ? kept : { ...kept, revision });
    }
  }

  /** Notes that the call has made an item itself, so that a later read of it says nothing of before. */
  noteNew(part: string, resource: string, item: JsonObject): void {
    this.#byName.set(nameOf(part, resource, item.id), undefined);
  }

  all(): readonly FoundItem[] {
    return [...this.#byName.values()].flatMap((found) => found ?? []);
  }
}

const nameOf = (part: string, resource: string, id: unknown): string => `${part} ${resource} ${id}`;

/** A copy with every digit of its numbers, since handwritten code may change the object itself. */
export const copyOf = (item: JsonObject): JsonObject => {
  const copy = jsonOfText(textOfJson(item));
  return isObject(copy) ? copy : {};
};
