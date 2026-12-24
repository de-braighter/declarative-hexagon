import { stepOfFour, stepOfThree } from "./utf8-long.ts";
import {
  BITS,
  Bytes,
  CONTINUATION,
  isContinuation,
  replacementStepOf,
  SIX_BITS,
  type Step,
} from "./utf8-step.ts";

const LEAD_OF_TWO = 0xc2;
const LEAD_OF_THREE = 0xe0;
const LEAD_OF_FOUR = 0xf0;
const PAST_LEADS = 0xf8;
const FIVE_BITS = 0x1f;

/**
 * Bytes of UTF-8 as a text, as Java's new String(bytes, UTF_8) reads them, which java.net.URLDecoder does: each
 * malformed sequence becomes one U+FFFD by the rules of the JDK. They differ from those of TextDecoder for an
 * encoded surrogate, and for a sequence that the end of the bytes cuts off.
 */
export const javaTextOfUtf8 = (bytes: Uint8Array): string => {
  let text = "";
  let position = 0;
  while (position < bytes.length) {
    const step = stepOf(bytes, position);
    text += step.text;
    if (step.isLast === true) {
      break;
    }
    position = step.next;
  }
  return text;
};

const stepOf = (bytes: Uint8Array, position: number): Step => {
  const lead = bytes[position] ?? 0;
  if (lead < CONTINUATION) {
    return { text: String.fromCharCode(lead), next: position + 1 };
  }
  if (lead >= LEAD_OF_TWO && lead < LEAD_OF_THREE) {
    return stepOfTwo(bytes, position, lead);
  }
  if (lead >= LEAD_OF_THREE && lead < LEAD_OF_FOUR) {
    return stepOfThree(bytes, position, lead);
  }
  if (lead >= LEAD_OF_FOUR && lead < PAST_LEADS) {
    return stepOfFour(bytes, position, lead);
  }
  return replacementStepOf(position + 1);
};

const stepOfTwo = (bytes: Uint8Array, position: number, lead: number): Step => {
  const second = bytes[position + 1];
  if (second === undefined) {
    return replacementStepOf(position + 1, true);
  }
  if (!isContinuation(second)) {
    return replacementStepOf(position + 1);
  }
  return {
    text: String.fromCharCode(((lead & FIVE_BITS) << BITS) | (second & SIX_BITS)),
    next: position + Bytes.two,
  };
};
