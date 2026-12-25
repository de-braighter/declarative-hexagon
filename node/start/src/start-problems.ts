import {
  EVERYBODY,
  elementTextsOf,
  type Json,
  memberOf,
  type Resource,
  SchemaType,
  textAt,
  typeOf,
} from "@de-braighter/hexagon-core";
import type { Hook } from "@de-braighter/hexagon-flow";
import { UNCHECKED_FORMATS } from "@de-braighter/hexagon-rest";
import { hookProblemsOf } from "./hook-problems.ts";

/** The types of a property that a store of rows can keep, as the Java build's store of SQL names them. */
const KEPT_TYPES: ReadonlySet<string> = new Set([
  SchemaType.string,
  SchemaType.integer,
  SchemaType.number,
  SchemaType.boolean,
  SchemaType.array,
  SchemaType.object,
]);

/**
 * The problems for which the Java build does not start an application of these resources, in its words and its
 * order: per resource a hook that no code registers and a property that no store of rows keeps; only when there
 * is none of those, an operation for a person where the application knows nobody. This build has no sign-in
 * yet, so every operation for a person is such a problem.
 */
export const startProblemsOf = (
  resources: readonly Resource[],
  hooksByName: ReadonlyMap<string, Hook>,
): readonly string[] => {
  const checkProblems = resources.flatMap((resource) => [
    ...hookProblemsOf(resource, hooksByName),
    ...kindProblemsOf(resource),
  ]);
  return checkProblems.length > 0 ? checkProblems : resources.flatMap(signInProblemsOf);
};

const kindProblemsOf = (resource: Resource): readonly string[] =>
  [...resource.properties]
    .filter(([, schema]) => !KEPT_TYPES.has(typeOf(schema)))
    .map(
      ([name]) =>
        `${resource.path}: property '${name}' is not a string, integer, number, boolean, list or object`,
    );

const signInProblemsOf = (resource: Resource): readonly string[] => {
  const closed = resource.operations
    .values()
    .filter((operation) => !(resource.accesses.get(operation.name) ?? EVERYBODY).isOpen)
    .map((operation) => operation.name);
  return closed.length === 0
    ? []
    : [
        `${resource.path}: the contract asks for a person, but the application has no sign-in, see [${closed.join(", ")}]`,
      ];
};

/**
 * The lists and objects of the contract. The Java build keeps them and checks what lies inside; this build
 * refuses to start with one until it does the same.
 */
export const nestedRefusalsOf = (resource: Resource): readonly string[] =>
  [...resource.properties]
    .filter(([, schema]) => typesOf(schema).some((type) => NESTED_TYPES.has(type)))
    .map(([name]) => `${resource.path}: the list or object '${name}'`);

/** Every type that a schema names, since a value may be of any of them. */
const typesOf = (schema: Json): readonly string[] => [
  typeOf(schema),
  ...elementTextsOf(memberOf(schema, "type")),
];

const NESTED_TYPES: ReadonlySet<string> = new Set([SchemaType.array, SchemaType.object]);

/**
 * The formats of the contract that this build does not check yet. Java's validator asserts each of them, so an
 * application with one would answer differently; this build refuses to start it instead.
 */
export const formatRefusalsOf = (resource: Resource): readonly string[] => {
  const schemas: (readonly [string, Json])[] = [
    ...resource.properties,
    ...[...resource.parameters].map(([name, parameter]) => [name, parameter.schema ?? null] as const),
  ];
  return schemas
    .map(([name, schema]) => [name, textAt(schema, "format")] as const)
    .filter(([, format]) => UNCHECKED_FORMATS.has(format))
    .map(([name, format]) => `${resource.path}: the format ${format} of '${name}'`);
};
