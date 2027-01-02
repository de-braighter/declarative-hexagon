import {
  isList,
  isObject,
  type Json,
  type JsonObject,
  type Resource,
  SearchParameter,
  sortPropertyOf,
} from "@de-braighter/hexagon-core";
import { withoutMember } from "../exact-member.ts";
import { isAdmitted, type Person } from "../person.ts";
import { Problem } from "../problem.ts";
import { HttpStatus } from "../status.ts";

/** The properties of the items that the person does not see, in the order of their names. */
export const unseenBy = ({ seen }: Resource, person: Person | undefined): readonly string[] =>
  [...seen]
    .filter(([, admitted]) => !isAdmitted(admitted, person))
    .map(([property]) => property)
    .sort();

/** The answer without what the person does not see. */
export const withoutUnseen = (answer: Json, unseen: readonly string[]): Json => {
  if (isList(answer)) {
    return answer.map((item) => withoutUnseen(item, unseen));
  }
  return isObject(answer) ? unseen.reduce(withoutMember, answer) : answer;
};

/** An item that somebody writes says nothing of what this person does not see, also not that it is empty. */
export const checkWritten = (item: JsonObject, unseen: readonly string[], person: Person | undefined): void =>
  refuseUnseen(
    unseen.find((property) => Object.hasOwn(item, property)),
    person,
  );

/** Nobody finds or sorts items by what this person does not see, since the order would tell it. */
export const checkAsked = (
  parameters: JsonObject,
  unseen: readonly string[],
  person: Person | undefined,
): void => {
  const { sort } = parameters;
  const sorted = typeof sort === "string" ? sortPropertyOf(sort) : undefined;
  refuseUnseen(
    unseen.find(
      (property) => property === sorted || (!NAMES.includes(property) && Object.hasOwn(parameters, property)),
    ),
    person,
  );
};

const NAMES: readonly string[] = Object.values(SearchParameter);

const refuseUnseen = (property: string | undefined, person: Person | undefined): void => {
  if (property === undefined) {
    return;
  }
  if (person === undefined) {
    throw new Problem(HttpStatus.unauthorized, "Sign in first");
  }
  const message = `needs a role that ${person.name} does not have`;
  throw new Problem(HttpStatus.forbidden, `'${property}' ${message}`, [{ property, message }]);
};
