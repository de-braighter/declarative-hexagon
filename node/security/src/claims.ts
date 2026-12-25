import { fail, JavaException } from "./java-exception.ts";
import { JavaNumber, javaTextOf } from "./java-text.ts";
import type { KeySet } from "./key-set.ts";
import type { NimbusJson, NimbusObject } from "./nimbus-json.ts";

/** What an ID token is checked against: who made it, for whom, with which keys, and the nonce of the sign-in. */
export interface Expected {
  readonly issuer: string;
  readonly client: string;
  readonly signatures: readonly string[];
  readonly keys: KeySet;
  readonly nonce: string;
  readonly now: () => number;
}

/** How far the clocks of the provider and of this application may differ, as Nimbus allows. */
export const CLOCK_SKEW_MILLISECONDS = 60_000n;
const MILLISECONDS_PER_SECOND = 1_000n;
const LONG_BITS = 64;
const LONG_MAX = 9_223_372_036_854_775_807n;
const LONG_MIN = -9_223_372_036_854_775_808n;
const INTEGER_TEXT = /^-?\d+$/;
const TIMES: readonly string[] = ["exp", "nbf", "iat"];
const TEXTS: readonly string[] = ["iss", "jti"];

/** The claims, read as Nimbus's JWTClaimsSet.parse reads them, with sub as a text. Throws what is wrong. */
export const claimTypesOf = (claims: NimbusObject): NimbusObject => {
  checkTypes(claims);
  const read = new Map(claims);
  const subject = claims.get("sub");
  if (subject instanceof JavaNumber) {
    read.set("sub", javaTextOf(subject));
  }
  return read;
};

const checkTypes = (claims: NimbusObject): void => {
  for (const [name, value] of claims) {
    if (!isOfItsType(name, value)) {
      fail(JavaException.badJwt, `The claim ${name} of the ID token has another type`);
    }
  }
};

const isOfItsType = (name: string, value: NimbusJson): boolean => {
  if (value === null) {
    return true;
  }
  if (TEXTS.includes(name)) {
    return typeof value === "string";
  }
  if (TIMES.includes(name)) {
    return value instanceof JavaNumber;
  }
  if (name === "sub") {
    return typeof value === "string" || value instanceof JavaNumber;
  }
  if (name === "aud") {
    return (
      typeof value === "string" || (Array.isArray(value) && value.every((item) => typeof item === "string"))
    );
  }
  return true;
};

/**
 * The time of a claim in milliseconds as Nimbus computes it: the number as a Java long, times 1000, in the 64 bits
 * of a long, so a time past about 9.2e15 seconds wraps around as it does in Java.
 */
export const millisecondsOf = (value: NimbusJson | undefined): bigint | undefined =>
  value instanceof JavaNumber
    ? BigInt.asIntN(LONG_BITS, javaLongOf(value) * MILLISECONDS_PER_SECOND)
    : undefined;

/** Gson reads an integer that fits as a Long, any other number as a Double, which longValue cuts and bounds. */
const javaLongOf = (number: JavaNumber): bigint => {
  if (INTEGER_TEXT.test(number.text) && BigInt(number.text) <= LONG_MAX && BigInt(number.text) >= LONG_MIN) {
    return BigInt(number.text);
  }
  if (Number.isNaN(number.value)) {
    return 0n;
  }
  const whole = BigInt(Math.trunc(Math.max(Math.min(number.value, Number.MAX_VALUE), -Number.MAX_VALUE)));
  if (whole > LONG_MAX) {
    return LONG_MAX;
  }
  return whole < LONG_MIN ? LONG_MIN : whole;
};

/** Nimbus's DateUtils.isAfter and isBefore move a time by the clock skew in a long, which may wrap as well. */
export const movedOf = (time: bigint, by: bigint): bigint => BigInt.asIntN(LONG_BITS, time + by);

export const audiencesOf = (audiences: NimbusJson | undefined): readonly NimbusJson[] => {
  if (typeof audiences === "string") {
    return [audiences];
  }
  return Array.isArray(audiences) ? audiences : [];
};

/** The claims checked as Nimbus's IDTokenClaimsVerifier checks them, then the party as the Java build does. */
export const checkClaims = (claims: NimbusObject, expected: Expected): void => {
  const audiences = claims.get("aud");
  const audience = audiencesOf(audiences);
  const party = claims.get("azp");
  const expiry = millisecondsOf(claims.get("exp"));
  const issued = millisecondsOf(claims.get("iat"));
  const now = BigInt(expected.now());
  const isAlright =
    claims.get("iss") === expected.issuer &&
    claims.get("sub") !== null &&
    claims.has("sub") &&
    audience.includes(expected.client) &&
    (party === undefined || party === null || typeof party === "string") &&
    expiry !== undefined &&
    issued !== undefined &&
    movedOf(expiry, CLOCK_SKEW_MILLISECONDS) > now &&
    (issued === now || movedOf(issued, -CLOCK_SKEW_MILLISECONDS) < now) &&
    claims.get("nonce") === expected.nonce;
  if (!isAlright) {
    fail(JavaException.badJwt, "The ID token was not made for this sign-in");
  }
  if (typeof party === "string" && party !== expected.client) {
    fail(JavaException.badJose, "The token was made for another application");
  }
};
