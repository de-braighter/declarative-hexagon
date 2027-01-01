import { daysBetween, MAX_DAYS, plusDays } from "./dates.ts";
import { Operation } from "./expression.ts";
import { InvalidRule, require } from "./invalid.ts";
import { boundedIntegerOf, MAX_DECIMAL_PLACES, Rational, RoundingMode } from "./rational.ts";
import { areEqualValues, booleanOf, listOf, rationalOf, recordOf, textOf, type Value } from "./value.ts";

type Apply = (operands: readonly Value[]) => Value;

const operandOf = (operands: readonly Value[], position: number): Value => operands[position] ?? null;
const first = (operands: readonly Value[]): Rational => rationalOf(operandOf(operands, 0));
const second = (operands: readonly Value[]): Rational => rationalOf(operandOf(operands, 1));
const comparisonOf = (operands: readonly Value[]): number => first(operands).compare(second(operands));

function roundOf(operands: readonly Value[]): Value {
  const places = boundedIntegerOf(second(operands), 0, MAX_DECIMAL_PLACES, "invalid decimal places");
  const mode = textOf(operandOf(operands, 2));
  require(mode === RoundingMode.halfUp || mode === RoundingMode.halfEven, "invalid rounding mode");
  return first(operands).round(places, mode);
}

function daysBetweenOf(operands: readonly Value[]): Value {
  return Rational.of(daysBetween(textOf(operandOf(operands, 0)), textOf(operandOf(operands, 1))));
}

function plusDaysOf(operands: readonly Value[]): Value {
  const days = boundedIntegerOf(second(operands), -MAX_DAYS, MAX_DAYS, "invalid number of days");
  return plusDays(textOf(operandOf(operands, 0)), days);
}

function appendOf(operands: readonly Value[]): Value {
  return Object.freeze([...listOf(operandOf(operands, 0)), operandOf(operands, 1)]);
}

/** The operations whose operands are all evaluated first, as Java's Kernel.apply holds them. */
const OPERATIONS: ReadonlyMap<string, Apply> = new Map<string, Apply>([
  ["+", (operands) => first(operands).add(second(operands))],
  ["-", (operands) => first(operands).add(second(operands).negate())],
  ["*", (operands) => first(operands).multiply(second(operands))],
  ["/", (operands) => first(operands).divide(second(operands))],
  ["**", (operands) => first(operands).power(second(operands))],
  ["neg", (operands) => first(operands).negate()],
  ["<", (operands) => comparisonOf(operands) < 0],
  ["<=", (operands) => comparisonOf(operands) <= 0],
  [">", (operands) => comparisonOf(operands) > 0],
  [">=", (operands) => comparisonOf(operands) >= 0],
  ["==", (operands) => areEqualValues(operandOf(operands, 0), operandOf(operands, 1))],
  ["!=", (operands) => !areEqualValues(operandOf(operands, 0), operandOf(operands, 1))],
  ["not", (operands) => !booleanOf(operandOf(operands, 0))],
  ["round", roundOf],
  ["utf16Length", (operands) => Rational.of(textOf(operandOf(operands, 0)).length)],
  ["append", appendOf],
  ["daysBetween", daysBetweenOf],
  ["plusDays", plusDaysOf],
]);

export function apply(operation: string, operands: readonly Value[]): Value {
  const operate = OPERATIONS.get(operation);
  if (operate === undefined) {
    throw new InvalidRule(`unknown operation ${operation}`);
  }
  return operate(operands);
}

/** A field of a record: whether it is there, whether it is null, or its value, which must be neither. */
export function fieldOf(operation: string, owner: Value, name: string): Value {
  const record = recordOf(owner);
  if (operation === Operation.has) {
    return record.has(name);
  }
  require(record.has(name), `absent field ${name}`);
  const value = record.get(name) ?? null;
  if (operation === Operation.isNull) {
    return value === null;
  }
  require(value !== null, `null field ${name}`);
  return value;
}
