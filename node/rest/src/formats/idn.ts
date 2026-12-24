import { IdnTable, isInTable } from "./idn-tables.ts";
import { punycodeOf } from "./punycode.ts";

const MOST_LABEL_LENGTH = 63;
const MOST_SIGNS_COMPOSED = 8;
/** A code point takes one or two code units of a text in JavaScript. */
const MOST_UNITS_PER_POINT = 2;
/** More labels than a domain of 253 signs in ASCII can hold, each of one sign and a dot. */
const MOST_LABELS = 127;
const ACE_PREFIX = "xn--";

/** The dots that IDNA reads between labels, RFC 3490 §3.1: the full stop and its ideographic and fullwidth forms. */
const DOTS = /[.\u3002\uFF0E\uFF61]/;
const LONE_DOT = /^[\u3002\uFF0E\uFF61]$/;

/** The signs that nameprep maps to nothing, RFC 3454 table B.1. */
// biome-ignore lint/suspicious/noMisleadingCharacterClass: each combining mark here is removed alone, as table B.1 asks.
const MAPPED_TO_NOTHING = /[\u00AD\u034F\u1806\u180B-\u180D\u200B-\u200D\u2060\uFE00-\uFE0F\uFEFF]/gu;

/**
 * The signs that nameprep prohibits, RFC 3491 §5, and those unassigned today: spaces and controls outside ASCII,
 * private use, non-characters, surrogates, signs that change the display, tags, and unassigned code points.
 */
const PROHIBITED =
  // biome-ignore lint/suspicious/noMisleadingCharacterClass: each combining mark here is prohibited alone, as RFC 3454 C.8 asks.
  /[\p{Zs}\u0080-\u009F\p{Co}\p{Cs}\p{Cn}\u0340\u0341\u06DD\u070F\u180E\u200E\u200F\u2028-\u202E\u2060-\u2063\u206A-\u206F\u2FF0-\u2FFB\uFFF9-\uFFFD\u{1D173}-\u{1D17A}\u{E0001}\u{E0020}-\u{E007F}]/u;

const PRINTABLE_ASCII_SPACE = " ";

const BEYOND_ASCII = /[^\p{ASCII}]/u;

const isAscii = (text: string): boolean => !BEYOND_ASCII.test(text);

/**
 * The signs that Java's tables of Unicode 3.2 prepare otherwise than today's case and NFKC: the dotless i, which
 * table B.2 does not fold, the iota below, which it folds to a space and an iota before NFKC can reorder it, and five
 * compatibility ideographs whose decomposition Unicode corrected after 3.2.
 */
const SIGNS_OF_UNICODE_3_2_BY_SIGN: Readonly<Record<string, string>> = {
  "\u0131": "\u0131",
  "\u037A": " \u03B9",
  "\u{2F868}": "\u{2136A}",
  "\u{2F874}": "\u5F33",
  "\u{2F91F}": "\u43AB",
  "\u{2F95F}": "\u7AAE",
  "\u{2F9BF}": "\u4D57",
};

/**
 * A sign folded as RFC 3454 table B.2 folds it: the lower case of its upper case, so `ß` becomes `ss` and an iota
 * below an iota, unless that came after Unicode 3.2, as for Georgian and Cherokee capitals, whose folding Java's
 * tables do not know.
 */
const foldingOf = (sign: string): string => {
  const kept = SIGNS_OF_UNICODE_3_2_BY_SIGN[sign];
  if (kept !== undefined) {
    return kept;
  }
  const folded = sign.toUpperCase().toLowerCase();
  return Array.from(folded).some((point) => isInTable(IdnTable.refused, point.codePointAt(0) ?? 0))
    ? sign
    : folded;
};

/** A text folded sign by sign, in NFKC. */
const foldedOf = (text: string): string => Array.from(text, foldingOf).join("").normalize("NFKC");

const pointsOf = (text: string): number[] => Array.from(text, (sign) => sign.codePointAt(0) ?? 0);

/**
 * Whether a prepared label keeps the bidi rule of RFC 3454 §6: one that holds a sign of class R or AL holds none of
 * class L, and starts and ends with one of class R or AL.
 */
const keepsBidiRule = (prepared: string): boolean => {
  const points = pointsOf(prepared);
  const isRightToLeft = (point: number): boolean => isInTable(IdnTable.rightToLeft, point);
  if (!points.some(isRightToLeft)) {
    return true;
  }
  const isLeftToRight = (point: number): boolean => isInTable(IdnTable.leftToRight, point);
  return !points.some(isLeftToRight) && isRightToLeft(points[0] ?? 0) && isRightToLeft(points.at(-1) ?? 0);
};

/**
 * Whether a label is too long for any label in ASCII, before it is prepared, so the time to prepare it is saved: NFKC
 * composes at most four code points into one, so more than four times 63 can never fit; it counts eight times over,
 * and code units, to be safe.
 */
const isBeyondAnyLabel = (unmapped: string): boolean =>
  unmapped.length > MOST_LABEL_LENGTH * MOST_SIGNS_COMPOSED * MOST_UNITS_PER_POINT;

/**
 * A label as nameprep prepares it, or none where it refuses one: a sign that Java's IDN refuses in any label, such as
 * one unassigned in Unicode 3.2, a prohibited sign after the mapping, or a break of the bidi rule. The ASCII space
 * nameprep leaves to STD3.
 */
const preparedOf = (label: string): string | undefined => {
  const unmapped = label.replace(MAPPED_TO_NOTHING, "");
  if (isBeyondAnyLabel(unmapped) || pointsOf(label).some((point) => isInTable(IdnTable.refused, point))) {
    return undefined;
  }
  // Table B.2 folds a sign such as a bold A, which NFKC writes as a capital, so folding and NFKC run twice here.
  const prepared = foldedOf(foldedOf(unmapped));
  const isProhibited = PROHIBITED.test(prepared.replaceAll(PRINTABLE_ASCII_SPACE, ""));
  return isProhibited || !keepsBidiRule(prepared) ? undefined : prepared;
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
 * case of upper case, NFKC and today's Unicode, with the tables of Unicode 3.2 that Java's IDN reads.
 */
export const asciiDomainOf = (domain: string): string => {
  if (isAscii(domain)) {
    return domain;
  }
  if (LONE_DOT.test(domain)) {
    return ".";
  }
  const labels = domain.split(DOTS);
  if (labels.length > MOST_LABELS) {
    return domain;
  }
  const isEndedByDot = labels.length > 1 && labels[labels.length - 1] === "";
  const asciiLabels = (isEndedByDot ? labels.slice(0, -1) : labels).map(asciiLabelOf);
  if (asciiLabels.some((label) => label === undefined)) {
    return domain;
  }
  return asciiLabels.join(".") + (isEndedByDot ? "." : "");
};
