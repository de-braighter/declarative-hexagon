import {
  Comparison,
  type JsonObject,
  Measure,
  memberOf,
  numberTextAt,
  plainTextOf,
  type Question,
  type QuestionCondition,
  sumTextOf,
  textAt,
  textOfJson,
} from "@de-braighter/hexagon-core";
import { type ColumnValue, columnOrderOf, columnValueAt } from "./column-order.ts";

/** Whether an order of two values fits a comparison. */
const FITS_BY_COMPARISON: Readonly<Record<Comparison, (order: number) => boolean>> = {
  [Comparison.is]: (order) => order === 0,
  [Comparison.below]: (order) => order < 0,
  [Comparison.above]: (order) => order > 0,
  [Comparison.atMost]: (order) => order <= 0,
  [Comparison.atLeast]: (order) => order >= 0,
};

/** The answer to a question about these items, as the SQL store finds it in its table. */
export const answerIn = (items: readonly JsonObject[], question: Question): string | undefined => {
  const { measure, property = "" } = question;
  const fitting = fittingOf(items, question);
  if (measure === Measure.count) {
    return String(fitting.length);
  }
  const values = fitting.map((item) => columnValueAt(item, property));
  if (measure === Measure.sum) {
    return sumTextOf(values.filter(({ value }) => value !== null).map(numberTextOf));
  }
  const [found] = values;
  return found === undefined ? undefined : answerOfValue(found);
};

/** The items that a question is about. */
export const fittingOf = (
  items: readonly JsonObject[],
  { conditions, except }: Question,
): readonly JsonObject[] =>
  items.filter(
    (item) =>
      (except === undefined || textAt(item, "id") !== except) &&
      conditions.every((condition) => isFitting(item, condition)),
  );

const isFitting = (item: JsonObject, { property, comparison, holder, key }: QuestionCondition): boolean => {
  const own = columnValueAt(item, property);
  const wanted = columnValueAt(holder, key);
  const isThere = own.value !== null && wanted.value !== null;
  return isThere && FITS_BY_COMPARISON[comparison](columnOrderOf(own, wanted));
};

const numberTextOf = ({ value, holder, key }: ColumnValue): string =>
  typeof value === "number" ? numberTextAt(holder, key, value) : "0";

/** The JSON text of a value. A number has one text, however it was written: 2.50 and 2.5 are the same answer. */
const answerOfValue = (found: ColumnValue): string =>
  typeof found.value === "number"
    ? plainTextOf(numberTextOf(found))
    : textOfJson(memberOf(found.holder, found.key) ?? null);
