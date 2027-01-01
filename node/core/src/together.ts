import { type Access, accessOf } from "./access.ts";
import { type ContractReading, targetOf } from "./contract-document.ts";
import { checkPathParameter, type Input, inputOf, JSON_TYPE, SCHEMA_PREFIX } from "./contract-operation.ts";
import { elementsOf, elementTextsOf, isTrueAt, type Json, memberOf, membersOf, textAt } from "./json.ts";
import { actionNamed, HttpMethod, type Operation } from "./operation.ts";
import { DefaultPart, type Parts } from "./resource.ts";
import { SchemaType } from "./schema-type.ts";

/** How an action is done with several items in one call, such as POST /bills/send: with all of them, or with none. */
export interface Together {
  /** The call beside the items, which a contract writes without an id. */
  readonly operation: Operation;
  readonly access: Access;
  /** The body: the ids of the items, and what the action takes. */
  readonly input: Input;
  /** How many items one call may name. */
  readonly most: number;
}

/** The property of the body that names the items. */
export const IDS = "ids";

/** More items in one transaction would keep the others waiting for too long. */
const MOST_ITEMS = 1000;

/** The path of one segment below a collection, such as /bills/send. */
const BESIDE_ITEMS = /^(\/[^{}]+)\/([a-z][A-Za-z0-9]*)$/;

/** Where a contract offers an action with several items. */
export interface PlaceOfTogether {
  readonly collection: string;
  readonly action: string;
  /** The same action with one item, as the contract describes it. */
  readonly ofOne: Json;
}

/** The place, if the contract has the same action on one item as well. Any other path is a collection of its own. */
export const placeOfTogether = (document: Json, path: string): PlaceOfTogether | undefined => {
  const [, collection, action] = BESIDE_ITEMS.exec(path) ?? [];
  if (collection === undefined || action === undefined) {
    return undefined;
  }
  const onItem = membersOf(memberOf(document, "paths")).find(
    ([other]) => other.replace(/\/\{[^/{}]+\}(?=\/[^/]+$)/, "/{}") === `${collection}/{}/${action}`,
  );
  const ofOne = memberOf(onItem?.[1], HttpMethod.post);
  return ofOne === undefined ? undefined : { collection, action, ofOne };
};

/** What a path of this kind says, with every problem of it; undefined where its body does not do. */
export const togetherOf = (
  reading: ContractReading,
  where: string,
  place: PlaceOfTogether,
  node: Json,
): { together?: Together; schemaNames: readonly string[] } => {
  for (const parameter of elementsOf(memberOf(node, "parameters"))) {
    checkPathParameter(reading, where, targetOf(reading, parameter));
  }
  const schemaNames = schemaNamesOfAnswer(reading, where, node);
  const access = accessOf(reading, where, node);
  const input = inputOf(reading, where, targetOf(reading, memberOf(node, "requestBody")));
  if (input === undefined) {
    return { schemaNames };
  }
  const most = mostOf(input);
  if (most === undefined) {
    reading.problems.push(
      `${where}: the request body has to be required, and has to name the items in a required property '${IDS}': { type: array, items: { type: string }, minItems: 1, maxItems: ${MOST_ITEMS} or less, uniqueItems: true }`,
    );
    return { schemaNames };
  }
  checkInputOfOne(reading, where, place, input);
  return {
    together: { operation: { ...actionNamed(place.action), isOnItem: false }, access, input, most },
    schemaNames,
  };
};

const mostOf = ({ schema, properties, isRequired }: Input): number | undefined => {
  const ids = properties.get(IDS);
  const [least, most] = [wholeAt(ids, "minItems"), wholeAt(ids, "maxItems")];
  const isRight =
    isRequired &&
    elementTextsOf(memberOf(schema, "required")).includes(IDS) &&
    textAt(ids, "type") === SchemaType.array &&
    textAt(memberOf(ids, "items"), "type") === SchemaType.string &&
    isTrueAt(ids, "uniqueItems") &&
    least !== undefined &&
    least >= 1 &&
    most !== undefined &&
    most >= least &&
    most <= MOST_ITEMS;
  return isRight ? most : undefined;
};

/** The whole number of a member, which a bound of a list always is. */
const wholeAt = (schema: Json | undefined, name: string): number | undefined => {
  const value = Number(memberOf(schema, name) ?? Number.NaN);
  return Number.isInteger(value) ? value : undefined;
};

/** Each item gets what the action takes, so the two bodies name the same. */
const checkInputOfOne = (
  reading: ContractReading,
  where: string,
  { collection, action, ofOne }: PlaceOfTogether,
  input: Input,
): void => {
  const body = targetOf(reading, memberOf(ofOne, "requestBody"));
  const schema = targetOf(reading, memberOf(memberOf(memberOf(body, "content"), JSON_TYPE), "schema"));
  const namesOfOne = membersOf(memberOf(schema, "properties")).map(([name]) => name);
  const namesOfAll = [...input.properties.keys()].filter((name) => name !== IDS);
  const isSame =
    !namesOfOne.includes(IDS) &&
    namesOfOne.length === namesOfAll.length &&
    namesOfOne.every((name) => namesOfAll.includes(name));
  if (!isSame) {
    reading.problems.push(
      `${where}: beside '${IDS}' the request body has to take the same as POST ${collection}/{id}/${action}`,
    );
  }
};

/** The items come back as a list of the item schema. */
const schemaNamesOfAnswer = (reading: ContractReading, where: string, node: Json): readonly string[] => {
  const response = targetOf(reading, memberOf(memberOf(node, "responses"), "200"));
  if (response === undefined) {
    reading.problems.push(`${where}: the contract must declare response 200`);
    return [];
  }
  if (membersOf(memberOf(response, "headers")).some(([name]) => name.toLowerCase() === "etag")) {
    reading.problems.push(`${where}: only reading one item answers an ETag`);
  }
  const schema = memberOf(memberOf(memberOf(response, "content"), JSON_TYPE), "schema");
  const reference = textAt(memberOf(schema, "items"), "$ref");
  if (reference.startsWith(SCHEMA_PREFIX)) {
    return [reference.slice(SCHEMA_PREFIX.length)];
  }
  reading.problems.push(
    `${where} response: needs an application/json schema that refers to ${SCHEMA_PREFIX}...`,
  );
  return [];
};

/** Only the parts of the start do several changes in one transaction. */
export const togetherProblemsOf = (
  path: string,
  parts: Parts,
  togethers: ReadonlyMap<string, Together>,
): readonly string[] =>
  parts.driving === DefaultPart.driving &&
  parts.usecase === DefaultPart.usecase &&
  parts.driven === DefaultPart.driven
    ? []
    : [...togethers.keys()]
        .sort()
        .map(
          (action) =>
            `${path}: '${action}' with several items needs the driving adapter '${DefaultPart.driving}', the use case '${DefaultPart.usecase}' and the driven adapter '${DefaultPart.driven}'`,
        );
