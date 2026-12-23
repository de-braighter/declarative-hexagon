// Judges a definition when it is stored, before any data is there: against the core, against the shape of its data,
// and by building it from data that is made of the shape.
import { build, Expressions, judge, type Source } from "./build.ts";
import { isCertain, readShape, sampleOf } from "./shape.ts";

const SHOWN = "with every block shown: ";
const LEAST = "for data that holds only what it must: ";
const BLOCKS = ["body", "row", "first", "rest"];
type Map_ = Record<string, unknown>;
const isMap = (v: unknown): v is Map_ => v !== null && typeof v === "object" && !Array.isArray(v);

/** The definition without its conditions, so that a block which the tried data does not reach is built too. */
function shownAlways(v: unknown): unknown {
  if (Array.isArray(v)) return v.map(shownAlways);
  if (!isMap(v)) return v;
  return Object.fromEntries(Object.entries(v).filter(([key]) => key !== "if").map(([key, member]) => [key, BLOCKS.includes(key) ? shownAlways(member) : member]));
}
const unconditional = (own: Map_): Map_ =>
  Object.fromEntries(Object.entries(own).map(([key, member]) => [key, ["body", "header", "footer"].includes(key) ? shownAlways(member) : member]));
const tried = (what: string, run: () => unknown) => {
  try { run(); } catch (thrown) { throw new Error(`${what}${(thrown as Error).message}`); }
};

/**
 * Refuses a definition that will not print. It must stay in the core, and each of its paths must lie in the shape.
 * Where the shape says of every part what it holds, the definition is then built three times from data made of the
 * shape: with every value, the same with every `if` left out, and with only the values that the data must hold.
 * So a text under the format `money`, a total of a column that the table lacks and a value that may be absent in a
 * comparison are found here. A trial is no proof: it finds what data of the shape shows, not what every value does.
 *
 * @param shape the shape of the data, as `readShape` reads it
 * @throws Error with the place in the definition
 */
export function check(source: Source, shape: unknown, themeFile?: Source): void {
  const known = readShape(shape);
  if (known === null || typeof known !== "object" || Array.isArray(known)) throw new Error("shape: the data of a document is an object of members");
  const options = { expressions: Expressions.core, shape: known };
  judge(source, themeFile, options);
  // Data cannot be made of an open shape, so nothing is built on trial then.
  if (!isCertain(known)) return;
  const full = sampleOf(known, true) as Map_;
  build(source, full, themeFile, options);
  if (isMap(source.definition)) tried(SHOWN, () => build({ ...source, definition: unconditional(source.definition as Map_) }, full, themeFile, options));
  tried(LEAST, () => build(source, sampleOf(known, false) as Map_, themeFile, options));
}
