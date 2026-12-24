import {
  BITS,
  Bytes,
  CONTINUATION,
  isContinuation,
  replacementStepOf,
  SIX_BITS,
  type Step,
} from "./utf8-step.ts";

const LEAD_OF_THREE = 0xe0;
const LEAD_OF_FOUR_HIGHEST = 0xf4;
const LEAD_OF_FOUR = 0xf0;
const FOUR_BITS = 0x0f;
const THREE_BITS = 0x07;
const FIRST_OVERLONG_LIMIT = 0x90;
const LAST_CONTINUATION = 0xbf;
const HIGH_NIBBLE = 0xf0;
const FIRST_SURROGATE = 0xd800;
const LAST_SURROGATE = 0xdfff;
const FIRST_SUPPLEMENTARY = 0x10000;
const LAST_CODE_POINT = 0x10ffff;
const TOP_THREE_BITS = 0xe0;

/** Whether the second byte cannot follow the lead of three bytes: an overlong E0 or no continuation. */
const isMalformedSecondOfThree = (lead: number, second: number | undefined): boolean =>
  (lead === LEAD_OF_THREE && second !== undefined && (second & TOP_THREE_BITS) === CONTINUATION) ||
  !isContinuation(second);

/** A character of three bytes, as the JDK reads it; an encoded surrogate is one malformed sequence. */
export const stepOfThree = (bytes: Uint8Array, position: number, lead: number): Step => {
  const second = bytes[position + 1];
  const third = bytes[position + Bytes.two];
  if (third === undefined) {
    const isMalformedNext = second !== undefined && isMalformedSecondOfThree(lead, second);
    return isMalformedNext ? replacementStepOf(position + 1) : replacementStepOf(position + 1, true);
  }
  if (isMalformedSecondOfThree(lead, second) || !isContinuation(third)) {
    return replacementStepOf(position + (isMalformedSecondOfThree(lead, second) ? Bytes.one : Bytes.two));
  }
  const code =
    ((lead & FOUR_BITS) << (Bytes.two * BITS)) | (((second ?? 0) & SIX_BITS) << BITS) | (third & SIX_BITS);
  const isSurrogate = code >= FIRST_SURROGATE && code <= LAST_SURROGATE;
  return isSurrogate
    ? replacementStepOf(position + Bytes.three)
    : { text: String.fromCharCode(code), next: position + Bytes.three };
};

/** Whether the second byte cannot follow the lead of four bytes, as the JDK's isMalformed4_2 asks. */
const isMalformedSecondOfFour = (lead: number, second: number): boolean =>
  (lead === LEAD_OF_FOUR && (second < FIRST_OVERLONG_LIMIT || second > LAST_CONTINUATION)) ||
  (lead === LEAD_OF_FOUR_HIGHEST && (second & HIGH_NIBBLE) !== CONTINUATION) ||
  !isContinuation(second);

/** A character of four bytes, as the JDK reads it, which becomes a surrogate pair. */
export const stepOfFour = (bytes: Uint8Array, position: number, lead: number): Step => {
  const [second, third, fourth] = [
    bytes[position + 1],
    bytes[position + Bytes.two],
    bytes[position + Bytes.three],
  ];
  if (fourth === undefined) {
    return stepOfCutFour(position, lead, second, third);
  }
  const code =
    ((lead & THREE_BITS) << (Bytes.three * BITS)) |
    (((second ?? 0) & SIX_BITS) << (Bytes.two * BITS)) |
    (((third ?? 0) & SIX_BITS) << BITS) |
    (fourth & SIX_BITS);
  const isWhole = isContinuation(second) && isContinuation(third) && isContinuation(fourth);
  if (!isWhole || code < FIRST_SUPPLEMENTARY || code > LAST_CODE_POINT) {
    return replacementStepOf(position + malformedLengthOfFour(lead, second ?? 0, third));
  }
  return { text: String.fromCodePoint(code), next: position + Bytes.four };
};

const malformedLengthOfFour = (lead: number, second: number, third: number | undefined): number => {
  if (lead > LEAD_OF_FOUR_HIGHEST || isMalformedSecondOfFour(lead, second)) {
    return 1;
  }
  return isContinuation(third) ? Bytes.three : Bytes.two;
};

/** Four bytes that the input cuts off: the JDK replaces them once and reads no further, unless one is malformed. */
const stepOfCutFour = (
  position: number,
  lead: number,
  second: number | undefined,
  third: number | undefined,
): Step => {
  if (lead > LEAD_OF_FOUR_HIGHEST || (second !== undefined && isMalformedSecondOfFour(lead, second))) {
    return replacementStepOf(position + 1);
  }
  if (third !== undefined && !isContinuation(third)) {
    return replacementStepOf(position + Bytes.two);
  }
  return replacementStepOf(position + 1, true);
};
