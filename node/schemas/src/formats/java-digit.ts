const DECIMAL_DIGIT = /^\p{Nd}$/u;
const DIGITS_PER_SET = 10;
const LETTER_VALUE = 10;
const FULLWIDTH_UPPER_A = 0xff21;
const FULLWIDTH_UPPER_Z = 0xff3a;
const FULLWIDTH_LOWER_A = 0xff41;
const FULLWIDTH_LOWER_Z = 0xff5a;

/** The value of a decimal digit of any script: its distance from the zero of its set, as Unicode lays them out. */
const decimalValueOf = (unit: number): number => {
  let start = unit;
  while (DECIMAL_DIGIT.test(String.fromCharCode(start - 1))) {
    start -= 1;
  }
  return (unit - start) % DIGITS_PER_SET;
};

/** The value of a Latin letter, plain or fullwidth, as a digit: A and a are 10, Z and z are 35. */
const letterValueOf = (unit: number): number | undefined => {
  const letters: ReadonlyArray<readonly [number, number]> = [
    ["A".charCodeAt(0), "Z".charCodeAt(0)],
    ["a".charCodeAt(0), "z".charCodeAt(0)],
    [FULLWIDTH_UPPER_A, FULLWIDTH_UPPER_Z],
    [FULLWIDTH_LOWER_A, FULLWIDTH_LOWER_Z],
  ];
  const range = letters.find(([first, last]) => unit >= first && unit <= last);
  return range === undefined ? undefined : unit - range[0] + LETTER_VALUE;
};

/**
 * The value of one UTF-16 unit as a digit of a radix, as Java's `Character.digit(char, int)` gives it: a decimal
 * digit of any script, or a Latin letter, also a fullwidth one. None when the unit is no digit of that radix.
 */
export const javaDigitOf = (unit: number, radix: number): number | undefined => {
  const value = DECIMAL_DIGIT.test(String.fromCharCode(unit)) ? decimalValueOf(unit) : letterValueOf(unit);
  return value !== undefined && value < radix ? value : undefined;
};

/**
 * The number that Java's `Integer.parseInt(text, radix)` reads, or none where it throws: an optional sign, then
 * one digit or more. The texts here are short, so the bounds of an int never matter.
 */
export const javaIntegerOf = (text: string, radix: number): number | undefined => {
  const isSigned = text.startsWith("+") || text.startsWith("-");
  const digits = isSigned ? text.slice(1) : text;
  if (digits === "") {
    return undefined;
  }
  const values = digits.split("").map((unit) => javaDigitOf(unit.charCodeAt(0), radix));
  if (values.includes(undefined)) {
    return undefined;
  }
  const value = values.reduce<number>((sum, digit) => sum * radix + (digit ?? 0), 0);
  return text.startsWith("-") ? -value : value;
};
