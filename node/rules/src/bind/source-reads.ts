import { type Source, SourceKind } from "./source.ts";

/** Java keeps the arguments of a JsonLogic source in a TreeMap, so they read in the order of their names. */
export const sortedOf = <Item>(itemsByName: ReadonlyMap<string, Item>): ReadonlyMap<string, Item> =>
  new Map([...itemsByName].sort(([first], [second]) => (first < second ? -1 : 1)));

/**
 * The properties of the stored item that a source needs, itself or through an argument of its calculation.
 * Where something stands in for a missing one, it needs none.
 */
export const storedPropertiesOf = (source: Source): readonly string[] =>
  source.kind === SourceKind.first
    ? []
    : [
        ...(source.kind === SourceKind.stored ? [source.property] : []),
        ...[...source.arguments.values()].flatMap(storedPropertiesOf),
      ];

/** Whether a source reads what is stored of the item, itself or through an argument of its calculation. */
export const readsStored = (source: Source): boolean =>
  source.kind === SourceKind.stored || [...source.arguments.values()].some(readsStored);
