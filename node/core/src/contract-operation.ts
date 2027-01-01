import { type ContractReading, targetOf } from "./contract-document.ts";
import {
  elementsOf,
  isObject,
  isTrueAt,
  type Json,
  type JsonObject,
  memberOf,
  membersOf,
  sizeOf,
  textAt,
} from "./json.ts";
import { type Operation, Operations } from "./operation.ts";
import { SchemaType, typeOf } from "./schema-type.ts";
import { withMember } from "./written.ts";

/** The request body of an action. */
export interface Input {
  /** Its schema, with the components beside it, so that every reference inside it can be followed. */
  readonly schema: JsonObject;
  readonly properties: ReadonlyMap<string, Json>;
  /** Whether a call without a body breaks the contract. */
  readonly isRequired: boolean;
}

/** Where a parameter of OpenAPI stands, as its member in says. */
export const ParameterPlace = { query: "query", header: "header", path: "path", cookie: "cookie" } as const;
export type ParameterPlace = (typeof ParameterPlace)[keyof typeof ParameterPlace];

const { string, integer, number, boolean } = SchemaType;
const QUERY_TYPES = new Set<string>([string, integer, number, boolean]);
export const JSON_TYPE = "application/json";
export const SCHEMA_PREFIX = "#/components/schemas/";

/** The properties of a schema by name, each with its reference followed. */
export const propertiesOf = (reading: ContractReading, schema: Json | undefined): ReadonlyMap<string, Json> =>
  new Map(
    membersOf(memberOf(schema, "properties")).map(([name, property]) => [
      name,
      targetOf(reading, property) ?? {},
    ]),
  );

/** A schema with the components of the document beside it, so that its references can be followed. */
export const withComponents = (reading: ContractReading, schema: JsonObject): JsonObject => {
  const components = memberOf(reading.document, "components");
  return components === undefined ? schema : withMember(schema, "components", components);
};

/** What an action takes besides the id; undefined, and a problem, if it is not an object with named properties. */
export const inputOf = (
  reading: ContractReading,
  where: string,
  body: Json | undefined,
): Input | undefined => {
  const found = targetOf(reading, memberOf(memberOf(memberOf(body, "content"), JSON_TYPE), "schema"));
  if (!isObject(found) || typeOf(found) !== "object" || sizeOf(memberOf(found, "properties")) === 0) {
    reading.problems.push(
      `${where}: the request body needs an application/json schema of type object with properties`,
    );
    return undefined;
  }
  const schema = withComponents(reading, found);
  return {
    schema,
    properties: propertiesOf(reading, schema),
    isRequired: isTrueAt(body, "required"),
  };
};

/** The query parameters of a list operation, with their schemas followed. */
export const listParametersOf = (
  reading: ContractReading,
  where: string,
  operation: Json | undefined,
): ReadonlyMap<string, JsonObject> => {
  const parameters = new Map<string, JsonObject>();
  for (const reference of elementsOf(memberOf(operation, "parameters"))) {
    const found = targetOf(reading, reference);
    const parameter: JsonObject = isObject(found) ? found : {};
    const schema = targetOf(reading, memberOf(parameter, "schema"));
    const resolved: JsonObject = schema === undefined ? parameter : withMember(parameter, "schema", schema);
    const name = textAt(resolved, "name");
    if (
      textAt(resolved, "in") !== ParameterPlace.query ||
      !QUERY_TYPES.has(textAt(memberOf(resolved, "schema"), "type"))
    ) {
      reading.problems.push(
        `${where}: parameter '${name}' is not a query parameter of type string, integer, number or boolean`,
      );
    } else {
      parameters.set(name, resolved);
    }
  }
  return parameters;
};

export const changesItem = (operation: Operation): boolean =>
  operation.isOnItem && operation.name !== Operations.read.name;

/** Whether the operation needs the header If-Match. Every other parameter but the id is reported. */
export const needsIfMatch = (
  reading: ContractReading,
  where: string,
  operation: Operation,
  node: Json | undefined,
): boolean => {
  let isFound = false;
  for (const reference of elementsOf(memberOf(node, "parameters"))) {
    const parameter = targetOf(reading, reference);
    const isCondition =
      changesItem(operation) &&
      textAt(parameter, "in") === ParameterPlace.header &&
      textAt(parameter, "name").toLowerCase() === "if-match";
    if (isCondition) {
      isFound = true;
      checkIfMatch(reading, where, parameter);
    } else {
      checkPathParameter(reading, where, parameter);
    }
  }
  return isFound;
};

const checkIfMatch = (reading: ContractReading, where: string, parameter: Json | undefined): void => {
  if (!isTrueAt(parameter, "required")) {
    reading.problems.push(
      `${where}: If-Match must be required, or a change without it overwrites everything. A caller may send *`,
    );
  }
  const schema = memberOf(parameter, "schema");
  if (sizeOf(schema) !== 1 || textAt(schema, "type") !== SchemaType.string) {
    reading.problems.push(
      `${where}: the schema of If-Match must be { type: string }, because anything else has no effect`,
    );
  }
};

/** Anything else than the id in the path would be ignored, so it is reported instead. */
export const checkPathParameter = (
  reading: ContractReading,
  where: string,
  parameter: Json | undefined,
): void => {
  if (textAt(parameter, "in") !== ParameterPlace.path) {
    reading.problems.push(`${where}: parameter '${textAt(parameter, "name")}' is not supported`);
  }
};

/** Whether the answer of a successful call declares the header ETag. */
export const answersTag = (
  reading: ContractReading,
  node: Json | undefined,
  operation: Operation,
): boolean => {
  const response = targetOf(reading, memberOf(memberOf(node, "responses"), String(operation.status)));
  return membersOf(memberOf(response, "headers")).some(([name]) => name.toLowerCase() === "etag");
};

/** The names of the item schemas that an operation refers to in its request and its answer. */
export const schemaNamesOf = (
  reading: ContractReading,
  where: string,
  operation: Operation,
  node: Json | undefined,
): readonly string[] => {
  const names: string[] = [];
  if (operation.name === Operations.create.name || operation.name === Operations.update.name) {
    addName(reading, `${where} request`, targetOf(reading, memberOf(node, "requestBody")), false, names);
  }
  const response = memberOf(memberOf(node, "responses"), String(operation.status));
  if (response === undefined) {
    reading.problems.push(`${where}: the contract must declare response ${operation.status}`);
  } else if (operation.name !== Operations.delete.name) {
    const isList = operation.name === Operations.list.name;
    addName(reading, `${where} response`, targetOf(reading, response), isList, names);
  }
  return names;
};

const addName = (
  reading: ContractReading,
  where: string,
  message: Json | undefined,
  isList: boolean,
  names: string[],
): void => {
  const schema = memberOf(memberOf(memberOf(message, "content"), JSON_TYPE), "schema");
  const reference = textAt(isList ? memberOf(schema, "items") : schema, "$ref");
  if (reference.startsWith(SCHEMA_PREFIX)) {
    names.push(reference.slice(SCHEMA_PREFIX.length));
  } else {
    reading.problems.push(`${where}: needs an application/json schema that refers to ${SCHEMA_PREFIX}...`);
  }
};
