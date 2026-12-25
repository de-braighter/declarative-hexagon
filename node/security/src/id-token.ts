import { compactVerify, importJWK } from "jose";
import { Charset } from "./charset.ts";
import { checkClaims, claimTypesOf, type Expected } from "./claims.ts";
import { fail, JavaException } from "./java-exception.ts";
import { headerOf, JwtKind, jwtOf } from "./jwt-syntax.ts";
import type { Key } from "./key-set.ts";
import { type NimbusObject, nimbusObjectOf } from "./nimbus-json.ts";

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

const JWT_TYPE = "jwt";
/**
 * Members of a header that no provider of OpenID Connect needs, and that Nimbus and jose would each judge by rules
 * of their own: both builds refuse a token that names them.
 */
const SPECIAL_MEMBERS: readonly string[] = ["crit", "b64"];
/** An RSA key of fewer bits can be broken; neither build verifies with one, and jose would refuse it. */
const LEAST_RSA_BITS = 2048;
const BITS_PER_BYTE = 8;
const CURVE_OF_SIGNATURE: Readonly<Record<string, string>> = {
  ES256: "P-256",
  ES384: "P-384",
  ES512: "P-521",
};

/**
 * The claims of an ID token that the provider made for this sign-in, checked in the order of Nimbus's
 * IDTokenValidator and DefaultJWTProcessor: its kind, its type, its claims as JSON, a key of the provider that
 * verifies its signature, then what the claims say. Throws what is wrong, named as Java names it.
 */
export const claimsOfIdToken = async (token: string, expected: Expected): Promise<NimbusObject> => {
  const jwt = jwtOf(token);
  if (jwt.kind === JwtKind.plain) {
    fail(JavaException.badJwt, "Signed ID token expected");
  }
  if (jwt.kind === JwtKind.encrypted) {
    fail(JavaException.badJwt, "Decryption of JWTs not configured");
  }
  const header = headerOf(jwt.parts[0] ?? "");
  if (SPECIAL_MEMBERS.some((member) => header.has(member))) {
    fail(JavaException.parse, "The header of the ID token names crit or b64, which a sign-in does not take");
  }
  const type = header.get("typ");
  if (typeof type === "string" && type.toLowerCase() !== JWT_TYPE) {
    fail(JavaException.badJose, `JOSE header typ (type) ${type} not allowed`);
  }
  const claims = claimTypesOf(payloadOf(jwt.parts[1] ?? ""));
  await verifySignature(token, header, expected);
  checkClaims(claims, expected);
  return claims;
};

const payloadOf = (part: string): NimbusObject => {
  try {
    return nimbusObjectOf(Buffer.from(part, Charset.base64url).toString(Charset.utf8));
  } catch {
    return fail(JavaException.badJwt, "Payload of JWS object is not a valid JSON object");
  }
};

/**
 * Tries every key that fits, as Nimbus's JWSVerificationKeySelector offers them; one must verify the signature.
 * A signature that this application does not accept finds no key, and the keys are not read for it.
 */
const verifySignature = async (token: string, header: NimbusObject, expected: Expected): Promise<void> => {
  const signature = String(header.get("alg"));
  if (!expected.signatures.includes(signature)) {
    fail(JavaException.badJose, NO_KEY);
  }
  const isFit = (key: Key): boolean => isKeyFor(key, signature, header);
  let fitting = (await expected.keys.keys()).filter(isFit);
  if (fitting.length === 0) {
    fitting = (await expected.keys.keysAgain()).filter(isFit);
  }
  const candidates = fitting.filter(isStrong);
  if (candidates.length === 0) {
    fail(JavaException.badJose, NO_KEY);
  }
  for (const key of candidates) {
    if (await isVerifiedBy(token, signature, key)) {
      return;
    }
  }
  fail(JavaException.badJws, "Signed JWT rejected: Invalid signature");
};

const NO_KEY = "Signed JWT rejected: Another algorithm expected, or no matching key(s) found";

const isVerifiedBy = async (token: string, signature: string, key: Key): Promise<boolean> => {
  try {
    await compactVerify(token, await importJWK({ ...key }, signature), { algorithms: [signature] });
    return true;
  } catch {
    return false;
  }
};

/** Nimbus's JWKMatcher for a header: the type of key, its use, its signature, its curve, its name and thumbprint. */
const isKeyFor = (key: Key, signature: string, header: NimbusObject): boolean => {
  const type = signature.startsWith("ES") ? "EC" : "RSA";
  const curve = CURVE_OF_SIGNATURE[signature];
  return (
    key.kty === type &&
    (key.use === undefined || key.use === "sig") &&
    (key.alg === undefined || key.alg === signature) &&
    (curve === undefined || key.crv === curve) &&
    isNamedAlike(key, header, "kid") &&
    isNamedAlike(key, header, THUMBPRINT)
  );
};

const THUMBPRINT = "x5t#S256";

/** Where the header names a key by the member, the key must hold the same text there. */
const isNamedAlike = (key: Key, header: NimbusObject, member: string): boolean => {
  const named = header.get(member);
  return typeof named !== "string" || key[member] === named;
};

/** Java's StrongKeys leaves a short RSA key out after Nimbus selected it, so the keys are not read again for it. */
const isStrong = (key: Key): boolean => key.kty !== "RSA" || modulusBitsOf(key.n ?? "") >= LEAST_RSA_BITS;

const modulusBitsOf = (encoded: string): number => {
  const bytes = Buffer.from(encoded, Charset.base64url);
  const first = bytes.findIndex((byte) => byte !== 0);
  return first < 0 ? 0 : (bytes.length - first - 1) * BITS_PER_BYTE + (bytes[first] ?? 0).toString(2).length;
};
