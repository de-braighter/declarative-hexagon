import { punycodeOf } from "./punycode.ts";

const LAST_ASCII = 0x7f;
const MOST_LABEL_LENGTH = 63;
const ACE_PREFIX = "xn--";

/** The dots that IDNA reads between labels, RFC 3490 §3.1: the full stop and its ideographic and fullwidth forms. */
const DOTS = /[.\u3002\uFF0E\uFF61]/;

/** The signs that nameprep maps to nothing, RFC 3454 table B.1. */
// biome-ignore lint/suspicious/noMisleadingCharacterClass: each combining mark here is removed alone, as table B.1 asks.
const MAPPED_TO_NOTHING = /[\u00AD\u034F\u1806\u180B-\u180D\u200B-\u200D\u2060\uFE00-\uFE0F\uFEFF]/gu;

/** The foldings of RFC 3454 table B.2 that lower case in JavaScript does not make. */
const FOLDINGS_BY_SIGN: Readonly<Record<string, string>> = {
  ß: "ss",
  ς: "σ",
  ϐ: "β",
  ϑ: "θ",
  ϕ: "φ",
  ϖ: "π",
  ϰ: "κ",
  ϱ: "ρ",
  ϵ: "ε",
  ẛ: "ṡ",
};

/**
 * The signs that nameprep prohibits, RFC 3491 §5, and those unassigned today: spaces and controls outside ASCII,
 * private use, non-characters, surrogates, signs that change the display, tags, and unassigned code points.
 */
const PROHIBITED =
  // biome-ignore lint/suspicious/noMisleadingCharacterClass: each combining mark here is prohibited alone, as RFC 3454 C.8 asks.
  /[\p{Zs}\u0080-\u009F\p{Co}\p{Cs}\p{Cn}\u0340\u0341\u06DD\u070F\u180E\u200E\u200F\u2028-\u202E\u2060-\u2063\u206A-\u206F\u2FF0-\u2FFB\uFFF9-\uFFFD\u{1D173}-\u{1D17A}\u{E0001}\u{E0020}-\u{E007F}]/u;

const PRINTABLE_ASCII_SPACE = " ";

const isAscii = (text: string): boolean =>
  Array.from(text).every((sign) => (sign.codePointAt(0) ?? 0) <= LAST_ASCII);

/** A label as nameprep prepares it, or none where it prohibits a sign; the ASCII space nameprep leaves to STD3. */
const preparedOf = (label: string): string | undefined => {
  const folded = Array.from(
    label.replace(MAPPED_TO_NOTHING, "").toLowerCase(),
    (sign) => FOLDINGS_BY_SIGN[sign] ?? sign,
  );
  const prepared = folded.join("").normalize("NFKC");
  return PROHIBITED.test(prepared.replaceAll(PRINTABLE_ASCII_SPACE, "")) ? undefined : prepared;
};

/** One label as Java's `IDN.toASCII` writes it without flags, or none where it throws. */
const asciiLabelOf = (label: string): string | undefined => {
  const prepared = isAscii(label) ? label : preparedOf(label);
  if (prepared === undefined || prepared === "") {
    return undefined;
  }
  if (!isAscii(prepared) && prepared.toLowerCase().startsWith(ACE_PREFIX)) {
    return undefined;
  }
  // Punycode writes at least one sign per code point, so a longer label is refused before its encoding, whose time
  // grows with the square of a label.
  if ([...prepared].length > MOST_LABEL_LENGTH) {
    return undefined;
  }
  const ascii = isAscii(prepared) ? prepared : ACE_PREFIX + punycodeOf(prepared).toLowerCase();
  return ascii.length > MOST_LABEL_LENGTH ? undefined : ascii;
};

/**
 * A domain in ASCII, as Apache's `DomainValidator.unicodeToASCII` writes it through Java's `IDN.toASCII`: an
 * ASCII domain stays as it is, and one that IDNA refuses stays as it is too. Nameprep is approximated here by lower
 * case, the foldings that lower case misses, NFKC and today's Unicode, where Java uses the tables of Unicode 3.2.
 */
export const asciiDomainOf = (domain: string): string => {
  if (isAscii(domain)) {
    return domain;
  }
  const labels = domain.split(DOTS);
  const isEndedByDot = labels.length > 1 && labels[labels.length - 1] === "";
  const asciiLabels = (isEndedByDot ? labels.slice(0, -1) : labels).map(asciiLabelOf);
  if (asciiLabels.some((label) => label === undefined)) {
    return domain;
  }
  return asciiLabels.join(".") + (isEndedByDot ? "." : "");
};
