import type { Json, JsonObject } from "@de-braighter/hexagon-core";
import { HttpStatus, Problem, type PropertyError } from "@de-braighter/hexagon-flow";
import type { ErrorObject, ValidateFunction } from "ajv";
import { Ajv2020 } from "ajv/dist/2020.js";
import { isFullDate } from "./full-date.ts";

/**
 * Each call reports every mistake, and a format of the contract is asserted, as the Java build's validator does.
 * The words of a mistake are ajv's own, so only the status and the properties compare with the Java build.
 */
const validators = new Ajv2020({
  allErrors: true,
  strict: false,
  logger: false,
  formats: { date: isFullDate },
});

/** A check of a value against the schema that refuses a mistake as a problem of the request. */
export type Check = (value: Json) => void;

export const checkOf = (schema: JsonObject): Check => {
  const validate: ValidateFunction = validators.compile(schema);
  return (value) => {
    if (validate(value)) {
      return;
    }
    const mistakes = validate.errors ?? [];
    const detail = mistakes.map(messageOf).sort().join("; ");
    const errors = mistakes.flatMap(propertyErrorsOf).sort(byPropertyAndMessage);
    throw new Problem(HttpStatus.badRequest, detail, errors);
  };
};

const messageOf = (mistake: ErrorObject): string =>
  `${mistake.instancePath || "/"}: ${mistake.message ?? "is wrong"}`;

/** A missing or an unknown property is reported at the item that should or should not have it. */
const propertyErrorsOf = (mistake: ErrorObject): PropertyError[] => {
  const property = propertyOf(mistake);
  return property === undefined ? [] : [{ property, message: mistake.message ?? "is wrong" }];
};

const propertyOf = (mistake: ErrorObject): string | undefined => {
  // ajv types the parameters of a mistake by its keyword; read as a record they are only looked at, never trusted.
  const { missingProperty, additionalProperty } = mistake.params as Record<string, unknown>;
  for (const named of [missingProperty, additionalProperty]) {
    if (typeof named === "string") {
      return named;
    }
  }
  const first = mistake.instancePath.split("/")[1];
  return first === undefined || first === "" ? undefined : first.replaceAll("~1", "/").replaceAll("~0", "~");
};

const byPropertyAndMessage = (first: PropertyError, second: PropertyError): number =>
  first.property === second.property
    ? Number(first.message > second.message) - Number(first.message < second.message)
    : Number(first.property > second.property) - Number(first.property < second.property);
