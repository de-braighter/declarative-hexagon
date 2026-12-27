const ZERO = 0x30;
const NINE = 0x39;
const BASE = 10;

/** Whether the sign at a place of a text is an ASCII digit, the only digit that Java's parsers of time read. */
export const isDigitAt = (text: string, place: number): boolean => {
  const sign = text.charCodeAt(place);
  return sign >= ZERO && sign <= NINE;
};

/** The number that ASCII digits from a place to an end write, or none when a sign between is no digit. */
export const numberAt = (text: string, start: number, end: number): number | undefined => {
  if (end > text.length) {
    return undefined;
  }
  const places = Array.from({ length: end - start }, (_, offset) => start + offset);
  if (!places.every((place) => isDigitAt(text, place))) {
    return undefined;
  }
  return places.reduce((value, place) => value * BASE + (text.charCodeAt(place) - ZERO), 0);
};
