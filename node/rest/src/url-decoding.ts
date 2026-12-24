import { javaTextOfUtf8 } from "./java-utf8.ts";

const ESCAPE = /^[0-9A-Fa-f]{2}$/;
const HEX = 16;
const ESCAPE_LENGTH = 3;

/**
 * A text of a URL with its escapes decoded, as Java decodes it: each run of %xx is bytes of UTF-8. A form, such as
 * a query string, also reads a plus as a space. A broken escape throws, as it does in Java.
 */
export const textOfEscapes = (text: string, isForm: boolean): string => {
  let decoded = "";
  let position = 0;
  while (position < text.length) {
    const character = text.charAt(position);
    if (character !== "%") {
      decoded += isForm && character === "+" ? " " : character;
      position += 1;
      continue;
    }
    const bytes: number[] = [];
    while (text.charAt(position) === "%") {
      bytes.push(byteOf(text.slice(position + 1, position + ESCAPE_LENGTH)));
      position += ESCAPE_LENGTH;
    }
    decoded += javaTextOfUtf8(Uint8Array.from(bytes));
  }
  return decoded;
};

const byteOf = (digits: string): number => {
  if (!ESCAPE.test(digits)) {
    throw new URIError(`An incomplete or illegal escape: %${digits}`);
  }
  return Number.parseInt(digits, HEX);
};
