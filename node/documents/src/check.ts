// Judges a definition when it is stored, before any data is there: against the core, against the
// shape of its data, and by building it from data that is made of the shape.
import { build, Expressions, judge, type Options, type Source } from "./build.ts";
import { BandKey } from "./context.ts";
import { isRecord, messageOf, type Entries } from "./record.ts";
import { isCertain, isObjectShape, readShape, sampleOfObject } from "./shape.ts";

const SHOWN = "with every block shown: ";
const LEAST = "for data that holds only what it must: ";
/** The keys of a block under which further blocks stand. */
const KEYS_OF_BLOCKS = ["body", "row", "first", "rest"];
const KEYS_OF_BODIES: readonly string[] = ["body", BandKey.header, BandKey.footer];

/**
 * A part of a definition without its conditions, so that a block which the tried data does not
 * reach is built too.
 */
function shownAlways(part: unknown): unknown {
  if (Array.isArray(part)) {
    return part.map(shownAlways);
  }
  if (!isRecord(part)) {
    return part;
  }
  const kept = Object.entries(part).filter(([key]) => key !== "if");
  return Object.fromEntries(
    kept.map(([key, member]) => [key, KEYS_OF_BLOCKS.includes(key) ? shownAlways(member) : member]),
  );
}

const unconditional = (own: Entries): Entries =>
  Object.fromEntries(
    Object.entries(own).map(([key, member]) => [
      key,
      KEYS_OF_BODIES.includes(key) ? shownAlways(member) : member,
    ]),
  );

/** Runs a trial, and says in what it refuses which trial it was. */
function tryOut(what: string, run: () => unknown): void {
  try {
    run();
  } catch (thrown) {
    throw new Error(`${what}${messageOf(thrown)}`);
  }
}

/**
 * Refuses a definition that will not print. It must stay in the core, and each of its paths must
 * lie in the shape. Where the shape says of every part what it holds, the definition is then built
 * three times from data made of the shape: with every value, the same with every `if` left out,
 * and with only the values that the data must hold. So a text under the format `money` and a total
 * of a column that the table lacks are found here. A trial is no proof: it finds what data of the
 * shape shows, not what every value does.
 *
 * @param shape the shape of the data, as `readShape` reads it
 * @throws Error with the place in the definition
 */
export function check(source: Source, shape: unknown, themeFile?: Source): void {
  const known = readShape(shape);
  if (!isObjectShape(known)) {
    throw new Error("shape: the data of a document is an object of members");
  }
  const options: Options = { expressions: Expressions.core, shape: known };
  judge(source, themeFile, options);
  // Data cannot be made of an open shape, so nothing is built on trial then.
  if (!isCertain(known)) {
    return;
  }
  const full = sampleOfObject(known, true);
  const least = sampleOfObject(known, false);
  build(source, full, themeFile, options);
  const { definition } = source;
  if (isRecord(definition)) {
    const shown = { ...source, definition: unconditional(definition) };
    tryOut(SHOWN, () => build(shown, full, themeFile, options));
  }
  tryOut(LEAST, () => build(source, least, themeFile, options));
}
