import { createHash } from "node:crypto";
import { callOf, segmentOf } from "@de-braighter/hexagon-core";
import type { Offer } from "@de-braighter/hexagon-rest";

/** What the clients of today accept, and no more. */
const LONGEST = 64;
/** The signs of the mark that a name gets where it would be shared or too long. */
const MARK = 8;
const NOT_IN_A_NAME = /[^A-Za-z0-9_-]/g;

/** One offer of the application with the name an agent knows it by. */
export interface Named {
  readonly name: string;
  readonly offer: Offer;
}

/**
 * A name for each operation of the application, such as library_loans_approve, in the order of the application, as
 * Java's Tools gives them. Whoever shares a name gets a mark, all of them, so a name never means another operation.
 */
export const namesOf = (offers: readonly Offer[]): readonly Named[] => {
  const wantedByName = new Map<string, number>();
  for (const offer of offers) {
    wantedByName.set(plainNameOf(offer), (wantedByName.get(plainNameOf(offer)) ?? 0) + 1);
  }
  const names = new Set<string>();
  const isTaken = (other: string): boolean => names.has(other) || wantedByName.has(other);
  const namedOf = (offer: Offer): Named => {
    const plain = plainNameOf(offer);
    const name =
      (wantedByName.get(plain) ?? 0) > 1 || plain.length > LONGEST ? markedOf(plain, offer, isTaken) : plain;
    names.add(name);
    return { name, offer };
  };
  return offers.map(namedOf);
};

const plainNameOf = (offer: Offer): string =>
  `${offer.path.slice(1)}_${segmentOf(offer.operation)}`.replace(NOT_IN_A_NAME, "_");

const markedOf = (name: string, offer: Offer, isTaken: (other: string) => boolean): string => {
  const mark = createHash("sha256").update(callOf(offer.path, offer.operation), "utf8").digest("hex");
  const start = name.slice(0, Math.min(name.length, LONGEST - MARK - 1));
  const candidates = Array.from(
    { length: mark.length - MARK },
    (_unused, from) => `${start}_${mark.slice(from, from + MARK)}`,
  );
  const marked = candidates.find((candidate) => !isTaken(candidate));
  if (marked === undefined) {
    throw new Error(`There is no name left for ${offer.path}`);
  }
  return marked;
};
