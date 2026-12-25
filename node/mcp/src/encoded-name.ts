import { javaTextOfUtf8 } from "@de-braighter/hexagon-rest";

/** How a name that a header cannot hold comes encoded, as =?base64?...?=. */
const OPENING = "=?base64?";
const CLOSING = "?=";
const ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/";
const PADDING = "=";
const BITS_OF_A_SIGN = 6;
const BITS_OF_A_BYTE = 8;
const BYTE = 0xff;
/** Where the first sign of a unit of four goes in the 24 bits of its three bytes. */
const FIRST_SHIFT = 18;

/** What the decoding of a unit stands at: its bits so far, the shift of the next sign, and the bytes of earlier units. */
interface Decoding {
  bits: number;
  shift: number;
  readonly bytes: number[];
}

/**
 * The name that the header Mcp-Name gives, decoded where it comes as =?base64?...?=, or undefined where that cannot
 * be decoded, as Java's door reads it with Base64.getDecoder and new String of the bytes as UTF-8: a leading BOM
 * stays, and an encoded surrogate is one U+FFFD.
 */
export const decodedNameOf = (header: string | undefined): string | undefined => {
  if (
    header === undefined ||
    !header.startsWith(OPENING) ||
    !header.endsWith(CLOSING) ||
    header.length < OPENING.length + CLOSING.length
  ) {
    return header;
  }
  const bytes = bytesOf(header.slice(OPENING.length, header.length - CLOSING.length));
  return bytes === undefined ? undefined : javaTextOfUtf8(new Uint8Array(bytes));
};

/** The bytes of a text of Base64 as Java's basic decoder reads it, or undefined where it throws. */
const bytesOf = (text: string): readonly number[] | undefined => {
  const decoding: Decoding = { bits: 0, shift: FIRST_SHIFT, bytes: [] };
  let position = 0;
  while (position >= 0 && position < text.length && text.charAt(position) !== PADDING) {
    position = afterSignOf(text, position, decoding);
  }
  if (position < 0) {
    return undefined;
  }
  const end = position < text.length ? afterPaddingOf(text, position, decoding.shift) : position;
  return end === text.length ? lastBytesOf(decoding) : undefined;
};

/** Takes one sign of the alphabet; -1 for a sign outside it. */
const afterSignOf = (text: string, position: number, decoding: Decoding): number => {
  const value = ALPHABET.indexOf(text.charAt(position));
  if (value < 0) {
    return -1;
  }
  decoding.bits |= value << decoding.shift;
  decoding.shift -= BITS_OF_A_SIGN;
  if (decoding.shift < 0) {
    decoding.bytes.push(
      decoding.bits >> (2 * BITS_OF_A_BYTE),
      (decoding.bits >> BITS_OF_A_BYTE) & BYTE,
      decoding.bits & BYTE,
    );
    decoding.shift = FIRST_SHIFT;
    decoding.bits = 0;
  }
  return position + 1;
};

/** The position after the padding, or -1 where Java names a wrong ending unit. */
const afterPaddingOf = (text: string, position: number, shift: number): number => {
  if (shift === FIRST_SHIFT) {
    return -1;
  }
  if (shift === BITS_OF_A_SIGN) {
    return text.charAt(position + 1) === PADDING ? position + 2 : -1;
  }
  return position + 1;
};

/** The bytes with those of a unit that the end cut short; undefined where one sign alone is left. */
const lastBytesOf = (decoding: Decoding): readonly number[] | undefined => {
  if (decoding.shift === BITS_OF_A_SIGN) {
    return [...decoding.bytes, decoding.bits >> (2 * BITS_OF_A_BYTE)];
  }
  if (decoding.shift === 0) {
    return [
      ...decoding.bytes,
      decoding.bits >> (2 * BITS_OF_A_BYTE),
      (decoding.bits >> BITS_OF_A_BYTE) & BYTE,
    ];
  }
  return decoding.shift === FIRST_SHIFT ? decoding.bytes : undefined;
};
