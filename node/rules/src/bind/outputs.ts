import { requireDate } from "../dates.ts";
import { Operation } from "../expression.ts";
import { InvalidRule, require } from "../invalid.ts";
import { fieldOf } from "../operations.ts";
import type { Rational } from "../rational.ts";
import { Kind, type Type, validate } from "../type.ts";
import { textOf, type Value } from "../value.ts";

/** A required scalar result of a rule and the contract of the property that stores it, as Java's RuleOutput. */
export interface RuleOutput {
  readonly path: string;
  readonly target: Type;
  readonly isDate: boolean;
}

/** The SQL decimal storage of the default adapters, in digits and decimal places. */
const DECIMAL_STORAGE_LIMIT = 100_000;
const ROOT = "$";
const PATH = /^[^.]+(\.[^.]+)*$/;
const LONG_MINIMUM = -(2n ** 63n);
const LONG_MAXIMUM = 2n ** 63n - 1n;
const TWO = 2n;
const FIVE = 5n;
const TEN = 10n;

/** The members of a result path; `$` names the result itself. */
export function segmentsOf(path: string): readonly string[] {
  if (path === ROOT) {
    return [];
  }
  require(PATH.test(path), `invalid result path '${path}'`);
  return path.split(".");
}

export function outputOf(path: string, target: Type, isDate = false): RuleOutput {
  segmentsOf(path);
  const isScalar = target.kind !== Kind.array && target.kind !== Kind.object;
  require(!target.nullable && isScalar, "expected a non-null scalar output contract");
  return { path, target, isDate };
}

/** The contract of a result path, checked before the rule runs: every member on the way must be required. */
export function selectedTypeOf(result: Type, path: string): Type {
  let selected = result;
  for (const segment of segmentsOf(path)) {
    const isRequired = !selected.nullable && selected.kind === Kind.object && selected.required.has(segment);
    require(isRequired, `expected required result path '${path}'`);
    const field = selected.fields.get(segment);
    require(field !== undefined, `unknown result path '${path}'`);
    selected = field;
  }
  require(!selected.nullable, `expected non-null result path '${path}'`);
  return selected;
}

/** The value at a result path of a rule's result. */
export function selectedOf(result: Value, path: string): Value {
  let selected = result;
  for (const segment of segmentsOf(path)) {
    selected = fieldOf(Operation.field, selected, segment);
  }
  return selected;
}

/** The value of an output as the store keeps it, checked against its contract, without rounding or truncation. */
export function convertedOf(output: RuleOutput, result: Value): Value {
  const selected = selectedOf(result, output.path);
  validate(output.target, selected);
  if (output.target.kind === Kind.integer) {
    requireLong(output, selected);
  } else if (output.target.kind === Kind.number) {
    requireStorable(output, selected);
  } else if (output.isDate) {
    requireDate(textOf(selected));
  }
  return selected;
}

function requireLong(output: RuleOutput, selected: Value): void {
  // validate admitted an integer, so the value is a rational.
  const { numerator } = selected as Rational;
  const isLong = numerator >= LONG_MINIMUM && numerator <= LONG_MAXIMUM;
  require(isLong, `result '${output.path}' cannot be represented exactly as ${Kind.integer.toUpperCase()}`);
}

/** As Java's BigDecimal division: exact only where the denominator has no prime factors but 2 and 5. */
function requireStorable(output: RuleOutput, selected: Value): void {
  // validate admitted a number, so the value is a rational.
  const number = selected as Rational;
  const places = decimalPlacesOf(number.denominator);
  if (places === undefined) {
    throw new InvalidRule(
      `result '${output.path}' cannot be represented exactly as ${Kind.number.toUpperCase()}`,
    );
  }
  const unscaled = (number.numerator < 0n ? -number.numerator : number.numerator) * TEN ** BigInt(places);
  const precision = (unscaled / number.denominator).toString().length;
  const isStorable = precision <= DECIMAL_STORAGE_LIMIT && places <= DECIMAL_STORAGE_LIMIT;
  require(isStorable, "result exceeds the SQL decimal storage range");
}

/** A number that a decimal holds exactly, as its plain digits: 1/8 is 0.125. */
export function decimalTextOf({ numerator, denominator }: Rational): string {
  const places = decimalPlacesOf(denominator);
  require(places !== undefined, "expected a number that a decimal holds exactly");
  const magnitude = numerator < 0n ? -numerator : numerator;
  const digits = ((magnitude * TEN ** BigInt(places)) / denominator).toString().padStart(places + 1, "0");
  const whole = digits.slice(0, digits.length - places);
  const sign = numerator < 0n ? "-" : "";
  return places === 0 ? `${sign}${whole}` : `${sign}${whole}.${digits.slice(-places)}`;
}

function decimalPlacesOf(denominator: bigint): number | undefined {
  let rest = denominator;
  let twos = 0;
  let fives = 0;
  for (; rest % TWO === 0n; twos += 1) {
    rest /= TWO;
  }
  for (; rest % FIVE === 0n; fives += 1) {
    rest /= FIVE;
  }
  return rest === 1n ? Math.max(twos, fives) : undefined;
}
