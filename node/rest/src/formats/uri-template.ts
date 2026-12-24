import { isDigitAt } from "./digits.ts";
import { BY_CODE_POINTS, JavaClass, wholeOf } from "./java-text.ts";
import type { FormatTest } from "./patterns.ts";

const { control, hexDigit, word } = JavaClass;
const ESCAPE = `%${hexDigit}{2}`;
const VARIABLE = `((${word}|${ESCAPE})(\\.?(${word}|${ESCAPE}))*(:[1-9][0-9]{0,3}|\\*)?)`;

/**
 * networknt's pattern of the format uri-template. It repeats a group once per sign, so a template of about 650,000
 * signs overflowed the stack of JavaScript's engine, and one of 1,500 that of Java's. It stays the definition, and
 * the tests compare `isUriTemplate` with it.
 */
export const URI_TEMPLATE_PATTERN = wholeOf(
  `([^${control}"'%<>\\^\`\\{|\\}]|${ESCAPE}|\\{[+#./;?&=,!@|]?${VARIABLE}(,${VARIABLE})*\\})*`,
  BY_CODE_POINTS,
);

const NOT_LITERAL = "\"'%<>^`{|}";
const OPERATORS = "+#./;?&=,!@|";
const MOST_PREFIX_DIGITS = 4;
const ESCAPE_LENGTH = 3;
const NOWHERE = -1;
const LAST_CONTROL = 0x1f;
const DELETE = 0x7f;
const HEX_DIGIT = /^[0-9a-fA-F]$/;
const WORD_SIGN = /^[a-zA-Z0-9_]$/;

const isHexPairAt = (text: string, place: number): boolean =>
  HEX_DIGIT.test(text.charAt(place)) && HEX_DIGIT.test(text.charAt(place + 1));

const isControl = (sign: number): boolean => sign <= LAST_CONTROL || sign === DELETE;

/** The place after one sign of a name, a letter, digit or underscore, or an escape; or nowhere. */
const afterNameSignOf = (text: string, place: number): number => {
  if (WORD_SIGN.test(text.charAt(place))) {
    return place + 1;
  }
  return text.charAt(place) === "%" && isHexPairAt(text, place + 1) ? place + ESCAPE_LENGTH : NOWHERE;
};

/** The place after `*`, or a colon and a prefix of 1 to 4 digits without a leading zero, if one stands there. */
const afterModifierOf = (text: string, place: number): number => {
  if (text.charAt(place) === "*") {
    return place + 1;
  }
  if (text.charAt(place) !== ":") {
    return place;
  }
  const first = place + 1;
  if (!isDigitAt(text, first) || text.charAt(first) === "0") {
    return NOWHERE;
  }
  let end = first + 1;
  while (end - first < MOST_PREFIX_DIGITS && isDigitAt(text, end)) {
    end += 1;
  }
  return end;
};

/** The place after a variable: names with single points between them, then a prefix or an explosion, if any. */
const afterVariableOf = (text: string, place: number): number => {
  let next = afterNameSignOf(text, place);
  let after = next;
  while (after !== NOWHERE) {
    next = after;
    after = afterNameSignOf(text, text.charAt(next) === "." ? next + 1 : next);
  }
  return next === NOWHERE ? NOWHERE : afterModifierOf(text, next);
};

/** The place after an expression whose brace stands before a place: an operator, variables between commas, a brace. */
const afterExpressionOf = (text: string, place: number): number => {
  const start = place < text.length && OPERATORS.includes(text.charAt(place)) ? place + 1 : place;
  let next = afterVariableOf(text, start);
  while (next !== NOWHERE && text.charAt(next) === ",") {
    next = afterVariableOf(text, next + 1);
  }
  return next !== NOWHERE && text.charAt(next) === "}" ? next + 1 : NOWHERE;
};

/** The place after the literal, escape or expression at a place, or nowhere if none stands there. */
const afterPartOf = (text: string, place: number): number => {
  const sign = text.charAt(place);
  if (sign === "{") {
    return afterExpressionOf(text, place + 1);
  }
  if (sign === "%") {
    return isHexPairAt(text, place + 1) ? place + ESCAPE_LENGTH : NOWHERE;
  }
  return isControl(text.charCodeAt(place)) || NOT_LITERAL.includes(sign) ? NOWHERE : place + 1;
};

/** Whether a text is a URI template as networknt's pattern judges it, read part by part without a stack. */
export const isUriTemplate: FormatTest = (text) => {
  let place = 0;
  while (place !== NOWHERE && place < text.length) {
    place = afterPartOf(text, place);
  }
  return place !== NOWHERE;
};
