// Judges a definition when it is stored, before any data is there: against the core, against the
// shape of its data, and by building it from data that is made of the shape.
import { build, Expressions, judge, type Options, type Source } from "./build.ts";
import { BandKey } from "./context.ts";
import { type Entries, isRecord, messageOf } from "./record.ts";
import { isCertain, isObjectShape, readShape, sampleOfObject } from "./shape.ts";

const SHOWN = "with every block shown: ";
const LEAST = "for data that holds only what it must: ";
/** The keys of a block under which further blocks stand. */
const KEYS_OF_BLOCKS = ["body", "row", "first", "rest"];
const THEME_KEY = "theme";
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

/** A definition or a theme with every `if` of its body, its header and its footer left out. */
function unconditional(entries: Entries): Entries {
  const shownOf = (key: string, member: unknown): unknown => {
    if (key === THEME_KEY && isRecord(member)) {
      return unconditional(member);
    }
    return KEYS_OF_BODIES.includes(key) ? shownAlways(member) : member;
  };
  return Object.fromEntries(Object.entries(entries).map(([key, member]) => [key, shownOf(key, member)]));
}

const unconditionalSource = (source: Source): Source =>
  isRecord(source.definition) ? { ...source, definition: unconditional(source.definition) } : source;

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
 * shape shows, not what every value does. Where the shape is open in any part, nothing is built on
 * trial, and only the core and the paths are judged.
 *
 * @param shape the shape of the data, as `readShape` reads it
 * @throws Error with the place in the definition
 */
export function check(source: Source, shape: unknown, themeFile?: Source): void {
  const known = readShape(shape);
  if (!isObjectShape(known)) {
    throw new Error("shape: the data of a document is an object of members");
  }
  judge(source, themeFile, { expressions: Expressions.core, shape: known });
  // Data cannot be made of an open shape, so nothing is built on trial then.
  if (!isCertain(known)) {
    return;
  }
  tryDefinition(
    source,
    { full: sampleOfObject(known, true), least: sampleOfObject(known, false) },
    themeFile,
  );
}

/** Data on trial: with every value and a row in every list, and with only what the data must hold. */
export type Trials = { full: Entries; least: Entries };

/**
 * Builds a definition three times from data that is made for it, after it was judged: with every value, the same
 * with every `if` left out, and with only the values that the data must hold.
 *
 * @throws Error with the trial and the place in the definition
 */
export function tryDefinition(source: Source, { full, least }: Trials, themeFile?: Source): void {
  // The definition is judged against the shape of the data already.
  const trial: Options = { expressions: Expressions.core };
  build(source, full, themeFile, trial);
  const shownTheme = themeFile && unconditionalSource(themeFile);
  tryOut(SHOWN, () => build(unconditionalSource(source), full, shownTheme, trial));
  tryOut(LEAST, () => build(source, least, themeFile, trial));
}
