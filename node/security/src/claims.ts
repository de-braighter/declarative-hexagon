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
const CLOCK_SKEW_MILLISECONDS = 60_000;
const MILLISECONDS_PER_SECOND = 1_000;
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

const secondsOf = (value: NimbusJson | undefined): number | undefined =>
  value instanceof JavaNumber ? Math.trunc(value.value) * MILLISECONDS_PER_SECOND : undefined;

const audiencesOf = (audiences: NimbusJson | undefined): readonly NimbusJson[] => {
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
  const expiry = secondsOf(claims.get("exp"));
  const issued = secondsOf(claims.get("iat"));
  const now = expected.now();
  const isAlright =
    claims.get("iss") === expected.issuer &&
    claims.get("sub") !== null &&
    claims.has("sub") &&
    audience.includes(expected.client) &&
    (party === undefined || party === null || typeof party === "string") &&
    expiry !== undefined &&
    issued !== undefined &&
    expiry + CLOCK_SKEW_MILLISECONDS > now &&
    (issued === now || issued - CLOCK_SKEW_MILLISECONDS < now) &&
    claims.get("nonce") === expected.nonce;
  if (!isAlright) {
    fail(JavaException.badJwt, "The ID token was not made for this sign-in");
  }
  if (typeof party === "string" && party !== expected.client) {
    fail(JavaException.badJose, "The token was made for another application");
  }
};
