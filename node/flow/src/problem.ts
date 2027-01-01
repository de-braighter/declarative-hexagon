import type { ItemReference } from "@de-braighter/hexagon-core";
import { HttpStatus } from "./status.ts";

/** What is wrong with one property of the request, or with one query parameter. */
export interface PropertyError {
  readonly property: string;
  readonly message: string;
  /** The place in the body as a JSON pointer, which may lie inside the property. A query parameter has none. */
  readonly at?: string;
}

/** A failure the caller should hear about. The endpoint answers it as application/problem+json. */
export class Problem extends Error {
  readonly status: HttpStatus;
  /** Empty if the failure is not about single properties. */
  readonly errors: readonly PropertyError[];

  constructor(status: HttpStatus, detail: string, errors: readonly PropertyError[] = []) {
    super(detail);
    this.name = "Problem";
    this.status = status;
    this.errors = errors;
  }
}

export const invalidProblemOf = (detail: string): Problem => new Problem(HttpStatus.badRequest, detail);

/** A mistake in one property of the request, or in one query parameter. */
export const invalidPropertyProblemOf = (property: string, message: string): Problem =>
  new Problem(HttpStatus.badRequest, `'${property}' ${message}`, [{ property, message }]);

/** A mistake at a place inside a property of the body. */
export const invalidPlaceProblemOf = (property: string, at: string, message: string): Problem =>
  new Problem(HttpStatus.badRequest, `'${at}' ${message}`, [{ property, message, at }]);

export const notFoundProblemOf = (id: string): Problem =>
  new Problem(HttpStatus.notFound, `No item with id ${id}`);

/** The item names others that are not there. */
export const missingItemsProblemOf = (missing: readonly ItemReference[]): Problem => {
  const errors = missing.map(({ property, to }) => ({ property, message: `names no item of ${to}` }));
  const detail = errors.map(({ property, message }) => `'${property}' ${message}`).join(", ");
  return new Problem(HttpStatus.unprocessableContent, detail, errors);
};

/** The item gets a number that shows a year, and has no date to take it from. */
export const missingDateProblemOf = (date: string, number: string): Problem => {
  const message = `has to hold a date, whose year '${number}' shows`;
  return new Problem(HttpStatus.unprocessableContent, `'${date}' ${message}`, [{ property: date, message }]);
};

/** The request is fine, but not in the state the item is in. */
export const conflictProblemOf = (detail: string): Problem => new Problem(HttpStatus.conflict, detail);

/** The caller has decided on a version of the item that is no longer the latest. */
export const changedProblemOf = (): Problem =>
  new Problem(HttpStatus.preconditionFailed, "The item has changed since it was read");
