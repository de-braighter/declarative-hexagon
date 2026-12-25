import { type JWTPayload, type JWTVerifyGetKey, jwtVerify } from "jose";

/** Only signatures that the provider alone can make. With HS256 this application could make them too. */
export const SIGNATURES: readonly string[] = [
  "RS256",
  "RS384",
  "RS512",
  "PS256",
  "PS384",
  "PS512",
  "ES256",
  "ES384",
  "ES512",
];

/** How far the clocks of the provider and of this application may differ, as Nimbus allows. */
const CLOCK_SKEW_SECONDS = 60;
const MILLISECONDS_PER_SECOND = 1_000;
const JWT_TYPE = "jwt";

/** What an ID token is checked against: who made it, for whom, with which keys, and the nonce of the sign-in. */
export interface Expected {
  readonly issuer: string;
  readonly client: string;
  readonly signatures: readonly string[];
  readonly keys: JWTVerifyGetKey;
  readonly nonce: string;
}

/**
 * The claims of an ID token that the provider made for this sign-in, checked as Nimbus's IDTokenValidator checks
 * them. Throws whatever is wrong with it.
 */
export const claimsOfIdToken = async (token: string, expected: Expected): Promise<JWTPayload> => {
  const { payload, protectedHeader } = await jwtVerify(token, expected.keys, {
    issuer: expected.issuer,
    audience: expected.client,
    algorithms: [...expected.signatures],
    clockTolerance: CLOCK_SKEW_SECONDS,
    requiredClaims: ["sub", "exp", "iat"],
  });
  const type = protectedHeader.typ;
  if (type !== undefined && type.toLowerCase() !== JWT_TYPE) {
    throw new Error("The token is of another type");
  }
  checkClaims(payload, expected);
  return payload;
};

const checkClaims = (payload: JWTPayload, expected: Expected): void => {
  const issued = payload.iat ?? 0;
  if (issued * MILLISECONDS_PER_SECOND > Date.now() + CLOCK_SKEW_SECONDS * MILLISECONDS_PER_SECOND) {
    throw new Error("The token was issued in the future");
  }
  if (payload.nonce !== expected.nonce) {
    throw new Error("The token was made for another sign-in");
  }
  const audiences = Array.isArray(payload.aud) ? payload.aud : [payload.aud];
  const party = payload.azp;
  if ((audiences.length > 1 && party === undefined) || (party !== undefined && party !== expected.client)) {
    throw new Error("The token was made for another application");
  }
};
