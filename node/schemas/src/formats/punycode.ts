/** The constants of Punycode, RFC 3492 §5, for IDNA. */
const BASE = 36;
const SMALLEST_THRESHOLD = 1;
const LARGEST_THRESHOLD = 26;
const SKEW = 38;
const DAMP = 700;
const INITIAL_BIAS = 72;
const INITIAL_CODE_POINT = 0x80;
const LETTERS = 26;
const DIGIT_ZERO = 0x30;
const LETTER_A = 0x61;
const HALF = 2;

/** The bias for the next delta, RFC 3492 §6.1. */
const biasOf = (delta: number, count: number, isFirst: boolean): number => {
  let scaled = isFirst ? Math.floor(delta / DAMP) : Math.floor(delta / HALF);
  scaled += Math.floor(scaled / count);
  let steps = 0;
  while (scaled > ((BASE - SMALLEST_THRESHOLD) * LARGEST_THRESHOLD) / HALF) {
    scaled = Math.floor(scaled / (BASE - SMALLEST_THRESHOLD));
    steps += BASE;
  }
  return steps + Math.floor(((BASE - SMALLEST_THRESHOLD + 1) * scaled) / (scaled + SKEW));
};

/** The sign that writes a digit of base 36: a to z, then 0 to 9. */
const signOf = (digit: number): string =>
  String.fromCharCode(digit < LETTERS ? LETTER_A + digit : DIGIT_ZERO + digit - LETTERS);

/** The threshold of a place of a variable-length integer, RFC 3492 §6.3. */
const thresholdOf = (place: number, bias: number): number =>
  Math.min(Math.max(place - bias, SMALLEST_THRESHOLD), LARGEST_THRESHOLD);

/** A delta written as a variable-length integer of base 36. */
const integerTextOf = (delta: number, bias: number): string => {
  let text = "";
  let rest = delta;
  for (let place = BASE; ; place += BASE) {
    const threshold = thresholdOf(place, bias);
    if (rest < threshold) {
      return text + signOf(rest);
    }
    text += signOf(threshold + ((rest - threshold) % (BASE - threshold)));
    rest = Math.floor((rest - threshold) / (BASE - threshold));
  }
};

/** What the encoder holds between two code points: the text so far, the next code point, the delta and the bias. */
interface Encoding {
  text: string;
  handled: number;
  next: number;
  delta: number;
  bias: number;
  readonly basics: number;
}

/** Writes the delta of one code point of the label, when it is the code point that the round encodes. */
const encodeCodePoint = (encoding: Encoding, codePoint: number): void => {
  if (codePoint < encoding.next) {
    encoding.delta += 1;
  }
  if (codePoint !== encoding.next) {
    return;
  }
  encoding.text += integerTextOf(encoding.delta, encoding.bias);
  encoding.bias = biasOf(encoding.delta, encoding.handled + 1, encoding.handled === encoding.basics);
  encoding.delta = 0;
  encoding.handled += 1;
};

/** Encodes every code point equal to the least that is not encoded yet, RFC 3492 §6.3. */
const encodeRound = (encoding: Encoding, codePoints: readonly number[]): void => {
  const least = Math.min(...codePoints.filter((codePoint) => codePoint >= encoding.next));
  encoding.delta += (least - encoding.next) * (encoding.handled + 1);
  encoding.next = least;
  for (const codePoint of codePoints) {
    encodeCodePoint(encoding, codePoint);
  }
  encoding.delta += 1;
  encoding.next += 1;
};

/** A label in Punycode, RFC 3492 §6.3, without the prefix `xn--`: its ASCII signs first, then the deltas of the rest. */
export const punycodeOf = (label: string): string => {
  const codePoints = Array.from(label, (sign) => sign.codePointAt(0) ?? 0);
  const basics = codePoints.filter((codePoint) => codePoint < INITIAL_CODE_POINT);
  const encoding: Encoding = {
    text: String.fromCodePoint(...basics) + (basics.length > 0 ? "-" : ""),
    handled: basics.length,
    next: INITIAL_CODE_POINT,
    delta: 0,
    bias: INITIAL_BIAS,
    basics: basics.length,
  };
  while (encoding.handled < codePoints.length) {
    encodeRound(encoding, codePoints);
  }
  return encoding.text;
};
