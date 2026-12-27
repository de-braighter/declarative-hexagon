/** A class of signs of `java.net.URI`: ASCII signs it takes as they are, and whether it takes an escape too. */
export interface SignClass {
  readonly signs: string;
  readonly isEscaped: boolean;
}

const FIRST_BEYOND_ASCII = 0x80;
const DIGITS = "0123456789";
const LETTERS = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ";
const ALPHANUMERICS = DIGITS + LETTERS;
const UNRESERVED = `${ALPHANUMERICS}-_.!~*'()`;

const plain = (signs: string): SignClass => ({ signs, isEscaped: false });
const escaped = (signs: string): SignClass => ({ signs, isEscaped: true });

/** The classes of signs of RFC 2396 as `java.net.URI` declares them, by the part of a URI they make. */
export const UriClass = {
  digit: plain(DIGITS),
  alpha: plain(LETTERS),
  alphanumeric: plain(ALPHANUMERICS),
  alphanumericOrDash: plain(`${ALPHANUMERICS}-`),
  hex: plain("0123456789ABCDEFabcdef"),
  digitOrDot: plain(`${DIGITS}.`),
  scheme: plain(`${ALPHANUMERICS}+-.`),
  uric: escaped(`${UNRESERVED};/?:@&=+$,[]`),
  path: escaped(`${UNRESERVED}:@&=+$,;/`),
  userInfo: escaped(`${UNRESERVED};:&=+$,`),
  registryName: escaped(`${UNRESERVED}$,;:@&=+`),
  server: escaped(`${UNRESERVED};:&=+$,.:@[]`),
  serverWithPercent: escaped(`${UNRESERVED};:&=+$,.:@[]%`),
  scopeId: plain(`${ALPHANUMERICS}_.`),
} as const;

/** Whether a UTF-16 unit is in a class, as `URI.match` asks it: never the sign 0, never a sign past ASCII. */
export const isOfClass = (unit: number, signClass: SignClass): boolean =>
  unit !== 0 && unit < FIRST_BEYOND_ASCII && signClass.signs.includes(String.fromCharCode(unit));
