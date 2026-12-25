// The bytes of a picture as the text that a page holds them in. Written here, since a page of a
// browser and Node.js name no common function that takes bytes.

const SIGNS = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/";
const BYTES_PER_GROUP = 3;
const SIGNS_PER_GROUP = 4;
const BITS_PER_BYTE = 8;
const BITS_PER_SIGN = 6;
const SIGN_MASK = 0x3f;
const PADDING = "=";

/** The four signs of up to three bytes; a missing byte leaves its sign as padding. */
function groupOf(bytes: Uint8Array, start: number): string {
  const held = Math.min(BYTES_PER_GROUP, bytes.length - start);
  let bits = 0;
  for (let offset = 0; offset < BYTES_PER_GROUP; offset += 1) {
    bits = bits * 2 ** BITS_PER_BYTE + (bytes[start + offset] ?? 0);
  }
  let signs = "";
  for (let place = SIGNS_PER_GROUP - 1; place >= 0; place -= 1) {
    signs +=
      place < BYTES_PER_GROUP - held
        ? PADDING
        : SIGNS.charAt(Math.floor(bits / 2 ** (BITS_PER_SIGN * place)) & SIGN_MASK);
  }
  return signs;
}

export function base64Of(bytes: Uint8Array): string {
  const groups: string[] = [];
  for (let start = 0; start < bytes.length; start += BYTES_PER_GROUP) {
    groups.push(groupOf(bytes, start));
  }
  return groups.join("");
}
