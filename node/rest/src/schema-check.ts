import type { Json, JsonObject } from "@de-braighter/hexagon-core";
import { HttpStatus, Problem, type PropertyError } from "@de-braighter/hexagon-flow";
import type { ErrorObject, ValidateFunction } from "ajv";
import { Ajv2020 } from "ajv/dist/2020.js";
import { isFullDate } from "./full-date.ts";
import type { Mistake } from "./mistake.ts";
import { pointerOf } from "./pointer.ts";

/**
 * Each call reports every mistake, and a format of the contract is asserted, as the Java build's validator does.
 * The words of a mistake are ajv's own, so only the status and the properties compare with the Java build.
 */
const validators = new Ajv2020({
  allErrors: true,
  strict: false,
  // A property may be named as a member that every object of JavaScript inherits, such as constructor.
  ownProperties: true,
  logger: false,
  formats: { date: isFullDate },
});

/** A check of a value against the schema that refuses a mistake as a problem of the request. */
export type Check = (value: Json) => void;

/** Mistakes that a check finds beside the schema, such as the bounds of a number judged on every digit. */
export type MoreMistakes = (value: Json) => readonly Mistake[];

/** What a check judges. Only a mistake in a body has a place to name. */
export const Judged = { body: "body", parameters: "parameters" } as const;
export type Judged = (typeof Judged)[keyof typeof Judged];

const NO_MORE_MISTAKES: MoreMistakes = () => [];

export const checkOf = (
  schema: JsonObject,
  judged: Judged,
  moreMistakesOf: MoreMistakes = NO_MORE_MISTAKES,
): Check => {
  const validate: ValidateFunction = validators.compile(schema);
  return (value) => {
    const mistakes = [
      ...(validate(value) ? [] : (validate.errors ?? []).filter(isOwnMistake).map(mistakeOf)),
      ...moreMistakesOf(value),
    ];
    if (mistakes.length === 0) {
      return;
    }
    const detail = mistakes
      .map((mistake) => `${mistake.path}: ${mistake.message}`)
      .sort()
      .join("; ");
    const errors = mistakes
      .flatMap((mistake) => propertyErrorsOf(mistake, judged))
      .sort(byPropertyPlaceAndMessage);
    throw new Problem(HttpStatus.badRequest, detail, errors);
  };
};

/** One problem as its detail and its errors name it. */
export const problemOfMistake = (mistake: Mistake): Problem =>
  new Problem(
    HttpStatus.badRequest,
    `${mistake.path}: ${mistake.message}`,
    propertyErrorsOf(mistake, Judged.body),
  );

/** ajv adds one that says no more than those of the name itself. */
const isOwnMistake = (mistake: ErrorObject): boolean => mistake.keyword !== "propertyNames";

const mistakeOf = (mistake: ErrorObject): Mistake => {
  const property = propertyOf(mistake);
  const message = mistake.message ?? "is wrong";
  const path = mistake.instancePath || "/";
  return property === undefined ? { path, message } : { path, property, at: placeOf(mistake), message };
};

/** A missing or an unknown property is reported at its own place, although no value stands there. */
const placeOf = (mistake: ErrorObject): string => {
  const named = namedPropertyOf(mistake);
  return named === undefined ? mistake.instancePath : mistake.instancePath + pointerOf([named]);
};

const propertyErrorsOf = ({ property, message, at }: Mistake, judged: Judged): PropertyError[] => {
  if (property === undefined) {
    return [];
  }
  return [
    at === undefined || judged === Judged.parameters ? { property, message } : { property, message, at },
  ];
};

/** The property of the item, also if the mistake lies somewhere inside it. */
const propertyOf = (mistake: ErrorObject): string | undefined => {
  const first = mistake.instancePath.split("/")[1];
  return first === undefined ? namedPropertyOf(mistake) : first.replaceAll("~1", "/").replaceAll("~0", "~");
};

const namedPropertyOf = (mistake: ErrorObject): string | undefined => {
  // ajv types the parameters of a mistake by its keyword; read as a record they are only looked at, never trusted.
  const { missingProperty, additionalProperty, unevaluatedProperty } = mistake.params as Record<
    string,
    unknown
  >;
  return [missingProperty, additionalProperty, unevaluatedProperty, mistake.propertyName].find(
    (named) => typeof named === "string",
  );
};

const byPropertyPlaceAndMessage = (first: PropertyError, second: PropertyError): number =>
  orderOf(first.property, second.property) ||
  orderOf(first.at ?? "", second.at ?? "") ||
  orderOf(first.message, second.message);

const orderOf = (first: string, second: string): number => Number(first > second) - Number(first < second);
