import {
  isList,
  isObject,
  type Json,
  type JsonObject,
  listOfElements,
  memberOf,
  membersOf,
  objectOfMembers,
  textAt,
} from "@de-braighter/hexagon-core";

const COMPONENTS = "#/components/";
export const DEFINITIONS = "$defs";
/** It would ask the client for a header of the protocol, and what stands in a contract is not meant that way. */
const MCP_HEADER = "x-mcp-header";
const REFERENCE = "$ref";

/** The definitions that a schema uses, by name, as they are bundled beside it. */
export type DefinitionsByName = Map<string, JsonObject>;

/**
 * A copy of the schema that stands alone, as Java's Tool bundles it: every reference into the components of the
 * contract leads into its own $defs, which hold the definitions it uses, and no others.
 */
export const bundledOf = (schema: JsonObject, components: Json | undefined): JsonObject => {
  const definitionsByName: DefinitionsByName = new Map();
  const bundled = collectedOf(schema, components, definitionsByName);
  if (definitionsByName.size === 0 || !isObject(bundled)) {
    return isObject(bundled) ? bundled : schema;
  }
  const names = [...definitionsByName.keys()].sort();
  const definitions = objectOfMembers(
    names.map((name) => [name, definitionsByName.get(name) ?? {}] as const),
  );
  return objectOfMembers([...membersOf(bundled), [DEFINITIONS, definitions]], bundled);
};

/** The node without the header of the protocol, with its references led into the definitions, which it collects. */
const collectedOf = (
  node: Json,
  components: Json | undefined,
  definitionsByName: DefinitionsByName,
): Json => {
  if (isList(node)) {
    return listOfElements(
      node.map((element) => collectedOf(element, components, definitionsByName)),
      node,
    );
  }
  if (!isObject(node)) {
    return node;
  }
  const reference = textAt(node, REFERENCE);
  const led = reference.startsWith(COMPONENTS) ? ledOf(reference, components, definitionsByName) : undefined;
  const members = membersOf(node)
    .filter(([name]) => name !== MCP_HEADER)
    .map(([name, member]) => [name, name === REFERENCE && led !== undefined ? led : member] as const)
    .map(([name, member]) => [name, collectedOf(member, components, definitionsByName)] as const);
  return objectOfMembers(members, node);
};

/** The reference into the definitions, collecting the one it names on the way; undefined where it names none. */
const ledOf = (
  reference: string,
  components: Json | undefined,
  definitionsByName: DefinitionsByName,
): string | undefined => {
  const steps = javaSplitOf(reference.slice(COMPONENTS.length), "/", 3);
  const [kind = "", key, rest] = steps;
  if (key === undefined) {
    return undefined;
  }
  const name = kind === "schemas" ? key : `${kind}.${key}`;
  if (!definitionsByName.has(name)) {
    // Kept before it is collected, so that a definition that leads back to itself ends.
    definitionsByName.set(name, {});
    const definition = memberOf(memberOf(components, kind), key.replaceAll("~1", "/").replaceAll("~0", "~"));
    const collected = isObject(definition) ? collectedOf(definition, components, definitionsByName) : {};
    definitionsByName.set(name, isObject(collected) ? collected : {});
  }
  return `#/${DEFINITIONS}/${name}${rest === undefined ? "" : `/${rest}`}`;
};

/** Java's String.split with a limit: at most so many parts, the last holding the rest, the empty ones kept. */
const javaSplitOf = (text: string, separator: string, most: number): readonly string[] => {
  const parts = text.split(separator);
  return parts.length <= most ? parts : [...parts.slice(0, most - 1), parts.slice(most - 1).join(separator)];
};
