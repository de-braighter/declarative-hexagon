import {
  isObject,
  isTrueAt,
  type Json,
  type JsonObject,
  memberOf,
  membersOf,
  type Operation,
  Operations,
  objectOfMembers,
  type Resource,
  segmentOf,
  textAt,
  textOfJson,
} from "@de-braighter/hexagon-core";
import { withExactMember, withoutMember } from "@de-braighter/hexagon-flow";
import { ContentType, formEncodedOf, Header, type Request } from "@de-braighter/hexagon-rest";
import { itemNamesOf, withIdsOf } from "./item-names.ts";
import type { Step } from "./step.ts";

/** Only a visit sends it. No port is open, so nobody else can. */
export const PERSON_HEADER = "x-scenario-person";

/** What one call of a scenario sends, beside the person who sends it. */
export interface Sent {
  readonly operation: Operation;
  readonly path: string;
  readonly query?: string;
  /** The version that a change builds on. */
  readonly ifMatch?: string;
  readonly body?: JsonObject;
}

export const requestOf = (
  person: string | undefined,
  { operation, path, query, ifMatch, body }: Sent,
): Request => ({
  method: operation.method.toUpperCase(),
  path,
  ...(query === undefined ? {} : { query }),
  headers: new Map([
    ...(ifMatch === undefined ? [] : [[Header.ifMatch, ifMatch] as const]),
    ...(person === undefined ? [] : [[PERSON_HEADER, person] as const]),
    ...(body === undefined ? [] : [[Header.contentType, ContentType.json] as const]),
  ]),
  body: new TextEncoder().encode(body === undefined ? "" : textOfJson(body)),
});

/** The search of a list, or undefined where the step asks for everything. */
export const queryOf = (step: Step, idsByName: ReadonlyMap<string, string>): string | undefined => {
  const members = membersOf(step.input);
  if (step.operation.name !== Operations.list.name || members.length === 0) {
    return undefined;
  }
  return members
    .map(([name, value]) => {
      const [item] = itemNamesOf(value);
      const text = isObject(value) && item !== undefined ? idsByName.get(item) : textAt(step.input, name);
      return `${formEncodedOf(name)}=${formEncodedOf(text ?? "")}`;
    })
    .join("&");
};

/**
 * What a step sends in its body, or undefined for nothing. An update sends the whole item, so what the step does not
 * name stays as this person has seen it.
 */
export const bodyOf = (
  step: Step,
  seen: JsonObject | undefined,
  idsByName: ReadonlyMap<string, string>,
): JsonObject | undefined => {
  if (!sendsBody(step)) {
    return undefined;
  }
  const isUpdate = step.operation.name === Operations.update.name;
  let body = isUpdate && seen !== undefined ? changeableOf(step.resource, seen) : objectOfMembers([]);
  for (const [name, said] of membersOf(step.input)) {
    const value: Json = withIdsOf(said, idsByName);
    body =
      said === null
        ? withoutMember(body, name)
        : withExactMember(body, name, value, { holder: step.input, key: name });
  }
  return body;
};

/** Whoever leaves the form of an action empty still sends it, where the contract asks for one. */
const sendsBody = ({ operation, resource, input }: Step): boolean => {
  if (!operation.isAction) {
    return operation.takesItem;
  }
  const declared = resource.actions.get(segmentOf(operation))?.input;
  return declared !== undefined && (declared.isRequired || membersOf(input).length > 0);
};

const changeableOf = (resource: Resource, seen: JsonObject): JsonObject =>
  membersOf(seen)
    .map(([name]) => name)
    .filter((name) => isTrueAt(resource.properties.get(name), "readOnly"))
    .reduce(withoutMember, seen);

/** The detail of a refusal, as the application gives it to a person. */
export const detailOf = (body: Json | undefined): string =>
  memberOf(body, "detail") === undefined ? "" : textAt(body, "detail");
