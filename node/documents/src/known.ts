// What is known of the data while a definition is read without it: the shape of each scope.
import { isOptional, memberOf, rowOf, type Shape } from "./shape.ts";

/**
 * The shape that a path is read in, and around it what encloses it, such as the document around
 * a row. `band` says that the scope lies in a header or a footer. `held` names the paths that an
 * `if` around this place has asked for, so they hold a value here.
 */
export type Known = { shape: Shape; parent?: Known; band?: boolean; held?: readonly string[] };

/**
 * The nearest scope whose shape holds the first name of a path, as a row reads what stands
 * around it.
 */
function holderOf(name: string, known: Known): Known | undefined {
  let holder: Known | undefined = known;
  while (holder && memberOf(holder.shape, name) === undefined) {
    holder = holder.parent;
  }
  return holder;
}

/** @throws Error where no scope holds the path */
export function shapeOfPath(path: string, known: Known): Shape {
  const [head = "", ...members] = path.split(".");
  const holder = holderOf(head, known);
  const memberOrNone = (shape: Shape | undefined, name: string): Shape | undefined =>
    shape === undefined ? undefined : memberOf(shape, name);
  const found = members.reduce(memberOrNone, holder && memberOf(holder.shape, head));
  if (found === undefined) {
    throw new Error(`"${path}" is not in the shape of the data`);
  }
  return found;
}

function isHeld(path: string, known: Known | undefined): boolean {
  if (known === undefined) {
    return false;
  }
  return known.held?.includes(path) === true || isHeld(path, known.parent);
}

/** Whether the data may hold no value at the path, and no `if` around this place has asked for one. */
export const mayBeAbsent = (path: string, known: Known): boolean =>
  isOptional(shapeOfPath(path, known)) && !isHeld(path, known);

/** The same scope inside a block that shows only if the path holds a value. */
export const heldBy = (known: Known, path: string): Known => ({
  ...known,
  held: [...(known.held ?? []), path],
});

/**
 * The scope of one row of a list.
 *
 * @param source the expression that reads the list, for the message
 * @throws Error where the shape is no list
 */
export function knownOfRow(list: Shape, source: string, around: Known): Known {
  const row = rowOf(list);
  if (row === undefined) {
    throw new Error(`"${source}" is not a list in the shape of the data`);
  }
  return { shape: row, parent: around, ...(around.band && { band: true }) };
}
