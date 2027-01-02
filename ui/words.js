// The page's own words, in the words that the application's ui.yaml gives them. Without one, the English words.

/** Every word of the page, by its English words; {name} stands for a value that the page puts in. */
let given = {};
/** Whether the page speaks English, which writes a name inside a sentence in small letters. */
let isEnglish = true;
/** The language that numbers are written in. */
let spoken = "en";

/** Whether the browser takes the tag; one such as de-1 has the form that ui.yaml allows and is still none. */
const isKnown = (language) => {
  try {
    return Intl.getCanonicalLocales(language).length > 0;
  } catch {
    return false;
  }
};

/** Takes the words and the language of the view, once it is there. */
export const takeWords = (words, language) => {
  given = words ?? {};
  spoken = isKnown(language) ? language : "en";
  isEnglish = language === undefined || language === "en" || language.startsWith("en-");
};

/** The words for a key, with each {name} replaced by its value. */
export const wordOf = (key, values = {}) =>
  (given[key] ?? key).replace(/\{([a-z]+)\}/g, (whole, name) => (name in values ? String(values[name]) : whole));

/** The most decimal places that a browser writes. */
const MOST_PLACES = 100;

/**
 * A number as the language writes it, with grouped digits and at least so many decimal places.
 * @param text the number as the application wrote it, so that no digit of a long one is lost
 */
export const numberOf = (text, decimals) => {
  const [whole, places = ""] = /^-?\d+(?:\.(\d+))?$/.exec(text) ?? [];
  // A number with a power of ten, such as 1e21, stays as it was written.
  if (whole === undefined || places.length > MOST_PLACES) return text;
  const shown = Math.max(decimals, places.length);
  return new Intl.NumberFormat(spoken, { minimumFractionDigits: shown, maximumFractionDigits: shown }).format(text);
};

const UNITS = ["B", "kB", "MB"];
const PER_UNIT = 1000;

/** The size of a file, short enough to compare. */
export const sizeOf = (bytes) => {
  const at = Math.min(UNITS.length - 1, Math.floor(Math.log10(Math.max(1, bytes)) / 3));
  const size = new Intl.NumberFormat(spoken, { maximumSignificantDigits: 3 }).format(bytes / PER_UNIT ** at);
  return `${size} ${UNITS[at]}`;
};

/** A date and a time of day with its offset, such as 2026-05-31T10:00:00.123Z. Another one says nothing of its moment. */
const MOMENT = /^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}.*(?:Z|[+-]\d{2}:\d{2})$/;

/** A moment as the language writes it, at the time of whoever looks at it. */
export const timeOf = (text) => {
  const moment = new Date(text);
  if (!MOMENT.test(text) || Number.isNaN(moment.getTime())) return text;
  return new Intl.DateTimeFormat(spoken, { dateStyle: "medium", timeStyle: "short" }).format(moment);
};

/** A name as it stands inside a sentence: in small letters in English, as it is in other languages. */
export const inSentenceOf = (name) => (isEnglish ? name.toLowerCase() : name);
