import type { Json } from "@de-braighter/hexagon-core";

/** The deepest nesting of lists and objects that Jackson reads, by its constraints of a stream; the root counts. */
export const MAX_DEPTH = 1000;

/** How deep lists and objects nest in a value: 0 for a scalar, 1 for a list or an object of scalars. */
export const depthOf = (value: Json): number => {
  let deepest = 0;
  let collections = [value].filter(isCollection);
  while (collections.length > 0) {
    deepest += 1;
    collections = collections.flatMap(childrenOf).filter(isCollection);
  }
  return deepest;
};

const isCollection = (value: Json): value is readonly Json[] | { readonly [name: string]: Json } =>
  typeof value === "object" && value !== null;

const childrenOf = (value: readonly Json[] | { readonly [name: string]: Json }): readonly Json[] =>
  Array.isArray(value) ? value : Object.values(value);
