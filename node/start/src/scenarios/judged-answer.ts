import {
  elementsOf,
  type Json,
  type JsonObject,
  memberOf,
  membersOf,
  objectOfMembers,
  SearchParameter,
  textAt,
} from "@de-braighter/hexagon-core";
import { type HttpStatus, textOfJson } from "@de-braighter/hexagon-flow";
import { withIdsOf } from "./item-names.ts";
import { isSameValue, type Place, valueInPlaceOf } from "./same-value.ts";
import type { ExpectedRefusal, Step } from "./step.ts";
import { detailOf } from "./step-request.ts";

const LEAST_REFUSAL: HttpStatus = 400;

/** What is wrong with the answer to a step that must be refused, or undefined. */
export const refusalFailureOf = (
  expected: ExpectedRefusal,
  status: number,
  body: Json | undefined,
): string | undefined => {
  const must = `must be refused with ${expected.status}`;
  if (status < LEAST_REFUSAL) {
    return `${must}, and was done`;
  }
  if (status !== expected.status) {
    return `${must}, and was with ${status}, ${detailOf(body)}`;
  }
  const { property, at } = expected;
  const isAbout = (error: Json): boolean =>
    textAt(error, "property") === property && (at === undefined || textAt(error, "at") === at);
  return property === undefined || elementsOf(memberOf(body, "errors")).some(isAbout)
    ? undefined
    : `the refusal must be about ${at ?? property}, and is: ${detailOf(body)}`;
};

/** What the item of the answer holds other than the step says, or undefined. */
export const itemFailureOf = (
  expected: JsonObject,
  item: Json,
  idsByName: ReadonlyMap<string, string>,
): string | undefined => {
  const differences = membersOf(expected).flatMap(([name, said]) => {
    const holder = objectOfMembers([[name, withIdsOf(said, idsByName)]], expected);
    const wanted = { holder, key: name };
    const found = { holder: item, key: name };
    return isSameValue(wanted, found) ? [] : [`${name} must be ${jsonAt(wanted)}, and is ${jsonAt(found)}`];
  });
  return differences.length === 0 ? undefined : differences.join("; ");
};

/** The JSON text of a value with every digit, which only its holder knows. */
const jsonAt = ({ holder, key }: Place): string => {
  const value = valueInPlaceOf({ holder, key }) ?? null;
  return typeof value === "number" ? textAt(holder, key) : textOfJson(value);
};

/** What the list holds other than the step says, or undefined. Its order counts if the step sorts. */
export const listFailureOf = (
  step: Step,
  items: readonly Json[],
  namesById: ReadonlyMap<string, string>,
): string | undefined => {
  const expected = elementsOf(step.expected).map(String);
  const found = items.map((item) => namesById.get(textAt(item, "id")) ?? "an item without a name");
  const isSorted = memberOf(step.input, SearchParameter.sort) !== undefined;
  const [wanted, listed] = isSorted ? [expected, found] : [expected.toSorted(), found.toSorted()];
  const isSame =
    wanted.length === listed.length && wanted.every((name, position) => name === listed[position]);
  return isSame ? undefined : `must list [${wanted.join(", ")}], and lists [${listed.join(", ")}]`;
};
