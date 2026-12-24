/**
 * The values of json-logic-java as Node holds them: a Java `Double` as a number, `String`, `Boolean`, `null`,
 * a `List` as an array and a `Map` as a Map. Equality, truth and text follow Java's `equals`, the library's
 * `truthy` and Java's `toString`, a deliberate copy of their behaviour (JSONLOGIC.md §1).
 */
import { PLAIN_LIMIT, PLAIN_LOWEST } from "./java-numbers.ts";

export type LogicValue = number | string | boolean | null | readonly LogicValue[] | LogicMap;
export type LogicMap = Map<string, LogicValue>;

export const isLogicList = (value: LogicValue): value is readonly LogicValue[] => Array.isArray(value);
export const isLogicMap = (value: LogicValue): value is LogicMap => value instanceof Map;

/** The library's `JsonLogic.truthy`: a map is no collection, so it is always true. */
export function isTruthy(value: LogicValue): boolean {
  if (value === null) {
    return false;
  }
  if (typeof value === "number") {
    return !Number.isNaN(value) && value !== 0;
  }
  if (typeof value === "string" || isLogicList(value)) {
    return value.length > 0;
  }
  return value !== false;
}

/** Java's `Objects.equals` on these values: `Double.equals` tells 0 from -0 and holds `NaN` equal to itself. */
export function isJavaEqual(left: LogicValue, right: LogicValue): boolean {
  // Numbers come first: JavaScript's identity holds 0 and -0 equal, where Double.equals does not.
  if (typeof left === "number" && typeof right === "number") {
    return Object.is(left, right);
  }
  if (left === right) {
    return true;
  }
  if (left === null || right === null) {
    return false;
  }
  if (isLogicList(left) && isLogicList(right)) {
    return (
      left.length === right.length &&
      left.every((item, position) => isJavaEqual(item, right[position] ?? null))
    );
  }
  return isLogicMap(left) && isLogicMap(right) && haveEqualEntries(left, right);
}

const haveEqualEntries = (left: LogicMap, right: LogicMap): boolean =>
  left.size === right.size &&
  [...left].every(([name, value]) => right.has(name) && isJavaEqual(value, right.get(name) ?? null));

/**
 * Visits every value inside, as Java's `hashCode` does before a hash set compares: like it, the visit never ends on
 * a map that holds itself, and the stack's end then refuses the run.
 */
export function visitAll(value: LogicValue): void {
  if (isLogicList(value)) {
    value.forEach(visitAll);
  } else if (isLogicMap(value)) {
    value.forEach(visitAll);
  }
}

/** The values in their order, each once, as Java's `LinkedHashSet` keeps them. */
export function distinctValuesOf(values: readonly LogicValue[]): LogicValue[] {
  const distinct: LogicValue[] = [];
  for (const value of values) {
    visitAll(value);
    if (!distinct.some((kept) => isJavaEqual(kept, value))) {
      distinct.push(value);
    }
  }
  return distinct;
}

/** Java's `Double.toString`, such as `1.0`, `1.0E7`, `1.0E-4` and `4.9E-324`. */
export function javaDoubleTextOf(value: number): string {
  if (Number.isNaN(value)) {
    return "NaN";
  }
  if (!Number.isFinite(value)) {
    return value > 0 ? "Infinity" : "-Infinity";
  }
  if (value === 0) {
    return Object.is(value, -0) ? "-0.0" : "0.0";
  }
  const magnitude = Math.abs(value);
  const { digits, exponent } = javaDigitsOf(magnitude);
  const sign = value < 0 ? "-" : "";
  if (magnitude >= PLAIN_LOWEST && magnitude < PLAIN_LIMIT) {
    return sign + plainTextOf(digits, exponent);
  }
  return `${sign}${digits[0]}.${digits.slice(1) || "0"}E${exponent}`;
}

interface Digits {
  readonly digits: string;
  readonly exponent: number;
}

const digitsOfExponential = (text: string): Digits => {
  const [mantissa = "", exponent = "0"] = text.split("e");
  return { digits: mantissa.replace(".", ""), exponent: Number(exponent) };
};

/**
 * The shortest digits that read back to the double, as JavaScript gives them, except where they are one digit:
 * Java then takes the closest of one or two digits, so `5e-324` is `4.9E-324` there.
 */
function javaDigitsOf(magnitude: number): Digits {
  const shortest = digitsOfExponential(magnitude.toExponential());
  if (shortest.digits.length > 1) {
    return shortest;
  }
  const twoDigits = magnitude.toExponential(1);
  const closer = digitsOfExponential(twoDigits);
  const isOther = closer.digits !== `${shortest.digits}0` || closer.exponent !== shortest.exponent;
  return isOther && Number(twoDigits) === magnitude ? closer : shortest;
}

function plainTextOf(digits: string, exponent: number): string {
  if (exponent < 0) {
    return `0.${"0".repeat(-exponent - 1)}${digits}`;
  }
  const whole = digits.slice(0, exponent + 1).padEnd(exponent + 1, "0");
  return `${whole}.${digits.slice(exponent + 1) || "0"}`;
}

/** Java's `toString` of a value; `null` alone has none, so the caller's `NullPointerException` is a refusal. */
export function javaTextOf(value: LogicValue): string | undefined {
  return value === null ? undefined : elementTextOf(value, null);
}

function elementTextOf(value: LogicValue, holder: LogicValue): string {
  if (value === null) {
    return "null";
  }
  if (value === holder) {
    return isLogicMap(value) ? "(this Map)" : "(this Collection)";
  }
  if (typeof value === "number") {
    return javaDoubleTextOf(value);
  }
  if (typeof value === "string" || typeof value === "boolean") {
    return String(value);
  }
  if (isLogicList(value)) {
    return `[${value.map((item) => elementTextOf(item, value)).join(", ")}]`;
  }
  return `{${[...value].map(([name, item]) => `${name}=${elementTextOf(item, value)}`).join(", ")}}`;
}
