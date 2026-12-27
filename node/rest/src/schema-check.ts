import type { Json, JsonObject } from "@de-braighter/hexagon-core";
import { HttpStatus, Problem, type PropertyError } from "@de-braighter/hexagon-flow";
import { formatsByName } from "@de-braighter/hexagon-schemas";
import type { ErrorObject, ValidateFunction } from "ajv";
import { Ajv2020 } from "ajv/dist/2020.js";
import { Judged, type Mistake } from "./mistake.ts";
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
  formats: formatsByName,
});

/** A check of a value against the schema that refuses a mistake as a problem of the request. */
export type Check = (value: Json) => void;

/** Mistakes that a check finds beside the schema, such as the bounds of a number judged on every digit. */
export type MoreMistakes = (value: Json) => readonly Mistake[];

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

/** A property that asks for another one is there, so its mistake lies in the object that holds both. */
const DEPENDENT_REQUIRED = "dependentRequired";

/** The keywords of a property that asks for another one. The mistake is of the one that asks. */
const ASKING_FOR_ANOTHER: ReadonlySet<string> = new Set([DEPENDENT_REQUIRED, "dependencies"]);

/** A missing or an unknown property is reported at its own place, although no value stands there. */
const placeOf = (mistake: ErrorObject): string => {
  const named = namedPropertyOf(mistake);
  return named === undefined || mistake.keyword === DEPENDENT_REQUIRED
    ? mistake.instancePath
    : mistake.instancePath + pointerOf([named]);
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
  const params = mistake.params as Record<string, unknown>;
  const { property, missingProperty, additionalProperty, unevaluatedProperty } = params;
  const named = ASKING_FOR_ANOTHER.has(mistake.keyword)
    ? property
    : (missingProperty ?? additionalProperty ?? unevaluatedProperty ?? mistake.propertyName);
  return typeof named === "string" ? named : undefined;
};

const byPropertyPlaceAndMessage = (first: PropertyError, second: PropertyError): number =>
  orderOf(first.property, second.property) ||
  orderOf(first.at ?? "", second.at ?? "") ||
  orderOf(first.message, second.message);

const orderOf = (first: string, second: string): number => Number(first > second) - Number(first < second);
