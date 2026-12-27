import { plainTextOf } from "./decimal.ts";
import { bigDecimalTextOf } from "./decimal-text.ts";
import { integerTextAt, noteIntegerText } from "./integer-texts.ts";
import { isList, isObject, type Json, type JsonObject, membersOf } from "./json.ts";
import { JsonTarget, jsonStringOf } from "./json-string.ts";
import { noteWritten, writtenOf } from "./written.ts";

/** A literal that Jackson reads as a decimal, since USE_BIG_DECIMAL_FOR_FLOATS holds: it has a point or an exponent. */
const DECIMAL_LITERAL = /[.eE]/;

/** The most digits that Jackson reads in one number, as its StreamReadConstraints set them by default. */
const MOST_NUMBER_DIGITS = 1000;
/** The longest name of a member that Jackson's reader takes, in UTF-16 units, as its StreamReadConstraints set it. */
const MOST_NAME_LENGTH = 50_000;

/** What the reviver of JSON.parse is told beside a value, in Node.js 24: the text it was read from. */
interface Source {
  readonly source?: string;
}

/**
 * The value of a JSON text, with each decimal's text noted beside its holder, as the Java build reads it: 2.50 is the
 * decimal 2.5, and 2.0 is the decimal 2, not the integer 2. Throws a SyntaxError for a text that is not JSON.
 * @param isBounded whether a number is held to the bounds of Jackson's reader, as for a text from outside. Java takes
 *   a number of a column from the driver as a BigDecimal, which knows no such bound.
 */
export const jsonOfText = (text: string, isBounded = true): Json => {
  const decimalsByHolder = new Map<object, Map<string, string>>();
  function noteDecimal(this: unknown, key: string, value: unknown, context?: Source): unknown {
    // Jackson refuses a name of more signs than it takes, and one with half of a pair of surrogates alone.
    if (isBounded && (key.length > MOST_NAME_LENGTH || !key.isWellFormed())) {
      throw new SyntaxError("A name that Jackson cannot read");
    }
    const source = context?.source;
    if (typeof value !== "number" || source === undefined || !isHolder(this)) {
      return value;
    }
    if (
      isBounded &&
      (source.replace(/[^0-9]/g, "").length > MOST_NUMBER_DIGITS || isScaleBeyondInt(source))
    ) {
      throw new SyntaxError("A number that Jackson cannot read");
    }
    if (DECIMAL_LITERAL.test(source)) {
      noteText(decimalsByHolder, this, key, bigDecimalTextOf(source));
    } else if (!Number.isSafeInteger(value)) {
      noteIntegerText(this, key, source);
    }
    return value;
  }
  const value: Json = JSON.parse(text, noteDecimal);
  for (const [holder, decimalTexts] of decimalsByHolder) {
    noteWritten(holder, { names: [], decimalTexts });
  }
  return value;
};

const noteText = (
  textsByHolder: Map<object, Map<string, string>>,
  holder: object,
  key: string,
  text: string,
): void => {
  textsByHolder.set(holder, (textsByHolder.get(holder) ?? new Map<string, string>()).set(key, text));
};

/** The scale of a BigDecimal, its count of places after the point, is an int; Java refuses a text whose scale is beyond. */
const isScaleBeyondInt = (source: string): boolean => {
  const [, fraction = "", power = "0"] = /^-?[0-9]*(?:\.([0-9]*))?(?:[eE]([-+]?[0-9]+))?$/.exec(source) ?? [];
  const scale = BigInt(fraction.length) - BigInt(power);
  return scale < LEAST_INT || scale > MOST_INT;
};

const LEAST_INT = -(2n ** 31n);
const MOST_INT = 2n ** 31n - 1n;

const isHolder = (value: unknown): value is object => typeof value === "object" && value !== null;

/**
 * The text of a number at a key of its holder: its decimal text if it was written as one, the digits it was read
 * from if a JavaScript number cannot hold them, else its own digits.
 */
export const numberTextAt = (holder: object, key: string, number: number): string =>
  writtenOf(holder).decimalTexts.get(key) ?? integerTextAt(holder, key) ?? String(number);

/** How a decimal is written: plain, as Jackson's WRITE_BIGDECIMAL_AS_PLAIN writes it, or as BigDecimal's toString. */
export const NumberForm = { plain: "plain", scientific: "scientific" } as const;
export type NumberForm = (typeof NumberForm)[keyof typeof NumberForm];

/** How a value is written: its decimals, and where the text goes. */
interface Writing {
  readonly form: NumberForm;
  readonly target: JsonTarget;
}

/** The JSON text of a value, with each decimal written plain as Jackson writes it, and the members in their order. */
export const textOfJson = (value: Json): string =>
  textOfMember(value, undefined, "", { form: NumberForm.plain, target: JsonTarget.bytes });

/** The JSON text of a value as Jackson's writeValueAsString writes it into a String: surrogates as they are. */
export const stringOfJson = (value: Json): string =>
  textOfMember(value, undefined, "", { form: NumberForm.plain, target: JsonTarget.text });

/** The JSON text of a value, with each decimal written in this form. */
export const textOfJsonIn = (value: Json, form: NumberForm): string =>
  textOfMember(value, undefined, "", { form, target: JsonTarget.bytes });

const textOfMember = (value: Json, holder: object | undefined, key: string, writing: Writing): string => {
  if (typeof value === "number") {
    return holder === undefined
      ? String(value)
      : numberTextOf(numberTextAt(holder, key, value), writing.form);
  }
  if (isList(value)) {
    return `[${value.map((element, position) => textOfMember(element, value, String(position), writing)).join(",")}]`;
  }
  if (isObject(value)) {
    return textOfObject(value, writing);
  }
  return typeof value === "string" ? jsonStringOf(value, writing.target) : JSON.stringify(value);
};

const numberTextOf = (text: string, form: NumberForm): string =>
  form === NumberForm.plain ? plainTextOf(text) : text;

const textOfObject = (object: JsonObject, writing: Writing): string => {
  const members = membersOf(object).map(
    ([name, member]) =>
      `${jsonStringOf(name, writing.target)}:${textOfMember(member, object, name, writing)}`,
  );
  return `{${members.join(",")}}`;
};
