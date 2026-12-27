import { audiencesOf, CLOCK_SKEW_MILLISECONDS, millisecondsOf, movedOf } from "./claims.ts";
import { isJavaBlank, javaTextOf } from "./java-text.ts";
import type { NimbusObject } from "./nimbus-json.ts";

/** What an access token is checked against: who made it, and the address of the request it is brought to. */
export interface Asked {
  readonly issuer: string;
  readonly audience: string;
  readonly now: () => number;
  /** Whether a program of this name may act in its own name. */
  readonly isAdmitted: (program: string) => boolean;
}

/** What a provider writes into an ID token only. That one says who has signed in, and lets nobody in. */
const OF_AN_ID_TOKEN: readonly string[] = ["nonce", "at_hash", "c_hash"];
/** The claims that name the client of a token, as providers call them, which no standard does. */
const OF_THE_CLIENT: readonly string[] = ["client_id", "azp", "appid"];
const GRANTS_OF_A_PROGRAM: readonly string[] = ["client-credentials", "client_credentials"];
const SERVICE_ACCOUNT = "service-account-";
const ID_TYPE = "ID";

/**
 * Whether the claims let the token act here, for a person or for an admitted program in its own name, as Nimbus's DefaultJWTClaimsVerifier checks them with
 * the audience, the issuer and the required exp and sub, and then Java's AccessTokens: no ID token, and no token
 * that another program got for itself.
 */
export const isAccepted = (claims: NimbusObject, asked: Asked): boolean =>
  isOfThisRequest(claims, asked) &&
  !isIdToken(claims) &&
  (isOfAPerson(claims) || isOfAnAdmittedProgram(claims, asked));

const isOfAnAdmittedProgram = (claims: NimbusObject, asked: Asked): boolean => {
  const program = programOf(claims);
  return program !== undefined && asked.isAdmitted(program);
};

/**
 * The name at the provider of the program that got the token for itself. Undefined where the token is of a person,
 * or names no program, or two, or the account of another, or has no subject.
 */
export const programOf = (claims: NimbusObject): string | undefined => {
  const subject = claims.get("sub");
  if (isOfAPerson(claims) || typeof subject !== "string" || isJavaBlank(subject)) {
    return undefined;
  }
  const names = new Set(
    OF_THE_CLIENT.filter((claim) => isPresent(claims, claim)).map((claim) => claims.get(claim)),
  );
  const [name] = names;
  return names.size === 1 && typeof name === "string" && isAccountOf(name, claims) ? name : undefined;
};

/**
 * Whether the account of the token, where it is one of a program, belongs to this program. Without this, a person who
 * signs in through the client of a program and may choose such a name would be taken for the program.
 */
const isAccountOf = (program: string, claims: NimbusObject): boolean => {
  const account = javaTextOf(claims.get("preferred_username"));
  return (
    !account.startsWith(SERVICE_ACCOUNT) ||
    account.toLowerCase() === `${SERVICE_ACCOUNT}${program.toLowerCase()}`
  );
};

const isOfThisRequest = (claims: NimbusObject, asked: Asked): boolean => {
  const expiry = millisecondsOf(claims.get("exp"));
  const notBefore = millisecondsOf(claims.get("nbf"));
  const now = BigInt(asked.now());
  return (
    audiencesOf(claims.get("aud")).includes(asked.audience) &&
    isPresent(claims, "sub") &&
    claims.get("iss") === asked.issuer &&
    expiry !== undefined &&
    expiry > movedOf(now, -CLOCK_SKEW_MILLISECONDS) &&
    (notBefore === undefined || notBefore < movedOf(now, CLOCK_SKEW_MILLISECONDS))
  );
};

const isPresent = (claims: NimbusObject, name: string): boolean =>
  claims.get(name) !== undefined && claims.get(name) !== null;

const isIdToken = (claims: NimbusObject): boolean =>
  isIdType(javaTextOf(claims.get("typ"))) || OF_AN_ID_TOKEN.some((name) => isPresent(claims, name));

/** A program can get a token for itself. There is no standard sign of that, so these are the ones that providers use. */
const isOfAPerson = (claims: NimbusObject): boolean => {
  const subject = claims.get("sub");
  const isNamedAsTheClient = (name: string): boolean => claims.get(name) === subject;
  const isItself =
    typeof subject !== "string" ||
    isJavaBlank(subject) ||
    subject.endsWith("@clients") ||
    OF_THE_CLIENT.some(isNamedAsTheClient) ||
    // Some providers name a person this way too, but then the token says what the person has allowed.
    (claims.get("oid") === subject && !isPresent(claims, "scp"));
  const isSaid =
    claims.get("idtyp") === "app" ||
    GRANTS_OF_A_PROGRAM.includes(javaTextOf(claims.get("gty"))) ||
    javaTextOf(claims.get("preferred_username")).startsWith(SERVICE_ACCOUNT);
  return !isItself && !isSaid;
};

/**
 * Java's "ID".equalsIgnoreCase(text): each sign alike in upper case, or in the lower case of that, which takes the
 * dotless ı and the dotted İ for an I as well. No other sign is an I or a D there.
 */
const isIdType = (text: string): boolean =>
  text.length === ID_TYPE.length &&
  SIGNS_OF_I.includes(text.charAt(0)) &&
  SIGNS_OF_D.includes(text.charAt(1));

const SIGNS_OF_I: readonly string[] = ["I", "i", "\u0131", "\u0130"];
const SIGNS_OF_D: readonly string[] = ["D", "d"];
