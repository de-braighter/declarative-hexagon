import { OpenPlace, type ReadApplication } from "@de-braighter/hexagon-core";
import type { Broker } from "@de-braighter/hexagon-messages";
import type { SignIn } from "@de-braighter/hexagon-rest";

/**
 * What a weave file can choose with set where this start runs it, as Java's Start.offers: what the start brings
 * anyway, and a database in memory for a part whose data may be lost, also where the others keep theirs.
 */
export const Offer = {
  rest: "rest",
  brokerInside: "broker in the process",
  databaseInMemory: "database in memory",
  inventedPersons: "invented persons",
  provider: "provider of OpenID Connect",
} as const;
export type Offer = (typeof Offer)[keyof typeof Offer];

/** The place that each offer fills, by the name of the offer. */
export type PlacesByOffer = ReadonlyMap<string, OpenPlace>;

/** All of them, for whoever only checks the files and does not know the place where the application runs. */
export const OFFERS: PlacesByOffer = new Map([
  [Offer.brokerInside, OpenPlace.broker],
  [Offer.databaseInMemory, OpenPlace.store],
  [Offer.inventedPersons, OpenPlace.signIn],
  [Offer.provider, OpenPlace.signIn],
  [Offer.rest, OpenPlace.http],
]);

/**
 * What there is to choose where the application runs. Where a broker outside carries the messages, nobody can choose
 * the one in the process, and a file that chooses another sign-in than the one there does not start.
 */
export const offersOf = (broker: Broker, signIn: SignIn | undefined): PlacesByOffer => {
  const missing = new Set<string>([Offer.inventedPersons, Offer.provider]);
  if (signIn !== undefined) {
    // Only a provider gives tokens, so only its sign-in names an issuer.
    missing.delete(signIn.issuer === undefined ? Offer.inventedPersons : Offer.provider);
  }
  // Only a broker outside the process has to be let deliver.
  if (broker.start !== undefined) {
    missing.add(Offer.brokerInside);
  }
  return new Map([...OFFERS].filter(([offer]) => !missing.has(offer)));
};

const PLACES: ReadonlySet<string> = new Set(Object.values(OpenPlace));

/** What a place asks for, such as store for library.store; the name of a part that is only asked for is no such place. */
const askedAt = (place: string): string => place.slice(place.lastIndexOf(".") + 1);

/** What is wrong with the choices of every file, in the words of Java's Weaver. */
export const choiceProblemsOf = (application: ReadApplication, offers: PlacesByOffer): readonly string[] => {
  // The sign-in belongs to the whole application, whichever of its files chooses it.
  const signIns = [...new Set(signInsSetIn(application))].sort();
  return [
    ...fileChoiceProblemsOf(application, offers),
    ...(signIns.length > 1
      ? [`set: the whole application has one signIn, and its files choose several: [${signIns.join(", ")}]`]
      : []),
  ];
};

const signInsSetIn = (application: ReadApplication): readonly string[] => {
  const own = application.declarations.set.get(OpenPlace.signIn);
  return [...(own === undefined ? [] : [own]), ...[...application.parts.values()].flatMap(signInsSetIn)];
};

const fileChoiceProblemsOf = (application: ReadApplication, offers: PlacesByOffer): readonly string[] => {
  const where = application.name === "" ? "" : `in part ${application.name}: `;
  const problems = [...application.declarations.set]
    .filter(([place]) => PLACES.has(askedAt(place)))
    .flatMap(([place, offer]) => choiceProblemOf(place, offer, offers) ?? [])
    .map((problem) => where + problem);
  return [
    ...problems,
    ...[...application.parts.values()].flatMap((part) => fileChoiceProblemsOf(part, offers)),
  ];
};

const choiceProblemOf = (place: string, offer: string, offers: PlacesByOffer): string | undefined => {
  const filled = offers.get(offer);
  if (filled === undefined) {
    return `set: the catalogue has no '${offer}' for ${place}, known are [${[...offers.keys()].sort().join(", ")}]`;
  }
  return filled === askedAt(place)
    ? undefined
    : `set: ${place} takes a ${askedAt(place)}, and '${offer}' is a ${filled}`;
};

/** The names of the parts whose items a weave file keeps in memory by a choice, with "" for the file itself. */
export const partsInMemoryOf = (
  application: ReadApplication,
  around: ReadonlyMap<string, string> = new Map(),
): ReadonlySet<string> => {
  const chosen = new Map([...around, ...application.declarations.set]);
  const own = chosen.get(OpenPlace.store) === Offer.databaseInMemory ? [application.name] : [];
  const inside = [...application.parts].flatMap(([name, part]) => [
    ...partsInMemoryOf(part, choicesInside(name, chosen)),
  ]);
  return new Set([...own, ...inside]);
};

/** What a file chooses for the stores inside one of its parts, by the place as the part names it. */
const choicesInside = (part: string, chosen: ReadonlyMap<string, string>): ReadonlyMap<string, string> =>
  new Map(
    [...chosen]
      .filter(([place]) => place.startsWith(`${part}.`))
      .map(([place, offer]) => [place.slice(part.length + 1), offer]),
  );
