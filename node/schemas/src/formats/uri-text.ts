import { isOfClass, type SignClass, UriClass } from "./uri-classes.ts";

/**
 * The refusal of `java.net.URI`'s parser, `URISyntaxException`. The parser here is a port of Java's, which throws
 * it from deep inside; a format answers it at the top, so a port that keeps the throws keeps the parser readable.
 */
export class UriSyntaxError extends Error {}

const ESCAPE = 0x25;
const ESCAPE_LENGTH = 3;
const LAST_PLAIN = 128;
const LAST_LOW_CONTROL = 0x1f;
const FIRST_HIGH_CONTROL = 0x7f;
const LAST_HIGH_CONTROL = 0x9f;
const SPACE_SIGN = /^[\p{Zs}\p{Zl}\p{Zp}]$/u;

/** Whether Java's `Character.isISOControl` holds for a UTF-16 unit. */
const isIsoControl = (unit: number): boolean =>
  unit <= LAST_LOW_CONTROL || (unit >= FIRST_HIGH_CONTROL && unit <= LAST_HIGH_CONTROL);

/** The text of a URI with the scanning steps of `java.net.URI.Parser`; each place counts UTF-16 units. */
export class UriText {
  readonly input: string;

  constructor(input: string) {
    this.input = input;
  }

  fail(): never {
    throw new UriSyntaxError(this.input);
  }

  isAt(start: number, end: number, sign: string): boolean {
    return start < end && this.input.startsWith(sign, start) && start + sign.length <= end;
  }

  /** The place after a sign at the start, or the start where another sign stands. */
  scanSign(start: number, end: number, sign: string): number {
    return this.isAt(start, end, sign) ? start + 1 : start;
  }

  /** The first place of a stop sign, or -1 where an error sign comes first. */
  scanUntil(start: number, end: number, stops: string, errors = ""): number {
    for (let place = start; place < end; place += 1) {
      const sign = this.input.charAt(place);
      if (errors.includes(sign)) {
        return -1;
      }
      if (stops.includes(sign)) {
        return place;
      }
    }
    return end;
  }

  /** The place after an escape `%` and two hex digits, or after one sign past ASCII that is no blank or control. */
  scanEscape(place: number, end: number, unit: number): number {
    if (unit === ESCAPE) {
      const isPair =
        place + ESCAPE_LENGTH <= end &&
        isOfClass(this.input.charCodeAt(place + 1), UriClass.hex) &&
        isOfClass(this.input.charCodeAt(place + 2), UriClass.hex);
      return isPair ? place + ESCAPE_LENGTH : this.fail();
    }
    const isOther = unit > LAST_PLAIN && !SPACE_SIGN.test(String.fromCharCode(unit)) && !isIsoControl(unit);
    return isOther ? place + 1 : place;
  }

  /** The place after one sign of a class, or after an escape where the class takes them, or the place itself. */
  nextOf(place: number, end: number, signClass: SignClass): number {
    if (place >= end) {
      return place;
    }
    const unit = this.input.charCodeAt(place);
    if (isOfClass(unit, signClass)) {
      return place + 1;
    }
    return signClass.isEscaped ? this.scanEscape(place, end, unit) : place;
  }

  /** The place after the signs of a class, and of escapes where the class takes them. */
  scan(start: number, end: number, signClass: SignClass): number {
    let place = start;
    for (
      let next = this.nextOf(start, end, signClass);
      next > place;
      next = this.nextOf(next, end, signClass)
    ) {
      place = next;
    }
    return place;
  }

  /** Fails unless every sign from a start to an end is of a class. */
  checkSigns(start: number, end: number, signClass: SignClass): void {
    if (this.scan(start, end, signClass) < end) {
      this.fail();
    }
  }
}
