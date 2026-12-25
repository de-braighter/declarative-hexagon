import { HttpStatus, Problem } from "@de-braighter/hexagon-flow";
import { type Asked, isAccepted } from "./access-claims.ts";
import { Charset } from "./charset.ts";
import { claimTypesOf } from "./claims.ts";
import { verifySignature } from "./id-token.ts";
import { JavaException, JavaFailure, javaNameOf } from "./java-exception.ts";
import { javaStrippedOf } from "./java-text.ts";
import { headerOf, JwtKind, jwtOf } from "./jwt-syntax.ts";
import type { KeySet } from "./key-set.ts";
import { type NimbusObject, nimbusObjectOf } from "./nimbus-json.ts";
import { refuseNullAudience, refuseUnplainHeader } from "./plain-token.ts";

/** The longest header Authorization that is read at all, as in Java. */
const MAX_LENGTH = 16_384;
const BEARER = "bearer ";
/** The types of a token that Java's AccessTokens takes, besides none, compared without case as Nimbus does. */
const TYPES: readonly string[] = ["at+jwt", "application/at+jwt", "jwt"];
/** The failures of a token itself; any other failure is one of reading the keys of the provider. */
const OF_THE_TOKEN: ReadonlySet<string> = new Set([
  JavaException.parse,
  JavaException.badJwt,
  JavaException.badJws,
  JavaException.badJose,
  JavaException.jose,
  JavaException.illegalArgument,
]);

/** What a token is checked by: the keys of the provider, the signatures it may use, and what the claims must say. */
export interface Checking extends Omit<Asked, "audience"> {
  readonly keys: KeySet;
  readonly signatures: readonly string[];
}

/** Thrown where the token says no, without saying more than the caller has to know. */
class Unaccepted extends Error {}

/**
 * The claims of the access token that the header Authorization brings, made by the provider for the address that
 * the request goes to, as Java's AccessTokens checks it with Nimbus's DefaultJWTProcessor. Whatever is wrong with
 * it is a Problem: 401, or 503 where the keys of the provider cannot be read.
 */
export const claimsOfAccessToken = async (
  authorization: string | undefined,
  audience: string,
  checking: Checking,
): Promise<NimbusObject> => {
  if (authorization === undefined) {
    throw new Problem(HttpStatus.unauthorized, "An access token of the provider is needed");
  }
  if (authorization.length > MAX_LENGTH || authorization.slice(0, BEARER.length).toLowerCase() !== BEARER) {
    throw refused();
  }
  try {
    const claims = await checkedClaimsOf(javaStrippedOf(authorization.slice(BEARER.length)), checking);
    if (!isAccepted(claims, { ...checking, audience })) {
      throw refused();
    }
    return claims;
  } catch (error) {
    throw problemOf(error, checking.keys);
  }
};

/** The steps of DefaultJWTProcessor: the kind, the type, the claims as JSON, the keys and the signature. */
const checkedClaimsOf = async (token: string, checking: Checking): Promise<NimbusObject> => {
  const jwt = jwtOf(token);
  if (jwt.kind !== JwtKind.signed) {
    throw new Unaccepted("A signed token is needed");
  }
  const header = headerOf(jwt.parts[0] ?? "");
  refuseUnplainHeader(jwt.parts, header);
  const type = header.get("typ");
  if (typeof type === "string" && !TYPES.includes(type.toLowerCase())) {
    throw new Unaccepted("Another type of token");
  }
  const payload = payloadOf(jwt.parts[1] ?? "");
  refuseNullAudience(payload);
  const claims = claimTypesOf(payload);
  await verifySignature(token, header, checking);
  return claims;
};

const payloadOf = (part: string): NimbusObject => {
  try {
    return nimbusObjectOf(Buffer.from(part, Charset.base64url).toString(Charset.utf8));
  } catch {
    throw new Unaccepted("The payload is no JSON object");
  }
};

const problemOf = (error: unknown, keys: KeySet): Problem => {
  if (error instanceof Problem) {
    return error;
  }
  if (error instanceof Unaccepted || (error instanceof JavaFailure && OF_THE_TOKEN.has(error.javaName))) {
    return refused();
  }
  // A token that names a key the provider did not have a moment ago; the keys were read twice just now.
  if (javaNameOf(error) === JavaException.rateLimitReached) {
    return keys.isAnswering() ? refused() : unavailable();
  }
  return unavailable();
};

const refused = (): Problem => new Problem(HttpStatus.unauthorized, "This access token does not count here");

const unavailable = (): Problem =>
  new Problem(
    HttpStatus.serviceUnavailable,
    "The provider cannot be reached to check the access token. Try again later",
  );
