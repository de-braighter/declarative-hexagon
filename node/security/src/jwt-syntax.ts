import { Charset } from "./charset.ts";
import { fail, JavaException } from "./java-exception.ts";
import { type NimbusObject, nimbusObjectOf } from "./nimbus-json.ts";

/** What Nimbus's JWTParser makes of a text: an unsecured, a signed or an encrypted JWT. */
export const JwtKind = { plain: "plain", signed: "signed", encrypted: "encrypted" } as const;
export type JwtKind = (typeof JwtKind)[keyof typeof JwtKind];

export interface Jwt {
  readonly kind: JwtKind;
  readonly parts: readonly string[];
}

const NONE = "none";
const SIGNED_PARTS = 3;
const ENCRYPTED_PARTS = 5;
/** The algorithms that Nimbus counts as JWE; any other names a JWS. */
const ENCRYPTIONS: ReadonlySet<string> = new Set([
  "RSA1_5",
  "RSA-OAEP",
  "RSA-OAEP-256",
  "RSA-OAEP-384",
  "RSA-OAEP-512",
  "A128KW",
  "A192KW",
  "A256KW",
  "dir",
  "ECDH-ES",
  "ECDH-ES+A128KW",
  "ECDH-ES+A192KW",
  "ECDH-ES+A256KW",
  "ECDH-1PU",
  "ECDH-1PU+A128KW",
  "ECDH-1PU+A192KW",
  "ECDH-1PU+A256KW",
  "A128GCMKW",
  "A192GCMKW",
  "A256GCMKW",
  "PBES2-HS256+A128KW",
  "PBES2-HS384+A192KW",
  "PBES2-HS512+A256KW",
]);
const TEXT_MEMBERS: readonly string[] = ["typ", "cty", "kid", "x5t", "x5t#S256", "jku", "x5u"];

const refuse = (what: string): never => fail(JavaException.parse, what);

/** The header of a JWT, a JSON object of base64url. */
export const headerOf = (part: string): NimbusObject =>
  nimbusObjectOf(Buffer.from(part, Charset.base64url).toString(Charset.utf8));

/** A JWT as Nimbus's JWTParser.parse reads it; throws what it cannot read. */
export const jwtOf = (text: string): Jwt => {
  const parts = text.split(".");
  if (parts.length < 2) {
    refuse("Missing dot delimiter(s)");
  }
  let header: NimbusObject;
  try {
    header = headerOf(parts[0] ?? "");
  } catch {
    return refuse("header");
  }
  const algorithm = header.get("alg");
  if (typeof algorithm !== "string") {
    refuse("alg");
  }
  if (algorithm === NONE) {
    return plainOf(parts);
  }
  return ENCRYPTIONS.has(String(algorithm)) ? encryptedOf(parts, header) : signedOf(parts, header);
};

const plainOf = (parts: readonly string[]): Jwt => {
  if (parts.length !== SIGNED_PARTS || parts[2] !== "") {
    refuse("plain JWT");
  }
  return { kind: JwtKind.plain, parts };
};

const signedOf = (parts: readonly string[], header: NimbusObject): Jwt => {
  if (parts.length !== SIGNED_PARTS || parts[2] === "") {
    refuse("signed JWT");
  }
  checkHeaderTypes(header);
  return { kind: JwtKind.signed, parts };
};

const encryptedOf = (parts: readonly string[], header: NimbusObject): Jwt => {
  if (parts.length !== ENCRYPTED_PARTS || typeof header.get("enc") !== "string") {
    refuse("encrypted JWT");
  }
  return { kind: JwtKind.encrypted, parts };
};

/** The members of a JWS header that Nimbus's JWSHeader.parse reads by their type. */
const checkHeaderTypes = (header: NimbusObject): void => {
  for (const name of TEXT_MEMBERS) {
    const value = header.get(name);
    if (value !== undefined && value !== null && typeof value !== "string") {
      refuse(name);
    }
  }
  const unencoded = header.get("b64");
  if (unencoded !== undefined && typeof unencoded !== "boolean") {
    refuse("b64");
  }
  const critical = header.get("crit");
  if (critical !== undefined && critical !== null && !(Array.isArray(critical) && critical.every(isText))) {
    refuse("crit");
  }
};

const isText = (value: unknown): boolean => typeof value === "string";

/** The claims of a signed JWT, which Nimbus reads where the way back is secured as a JWT. */
export const claimsOfSigned = (jwt: Jwt): NimbusObject => {
  if (jwt.kind === JwtKind.plain) {
    refuse("The JWT must not be plain");
  }
  try {
    return nimbusObjectOf(Buffer.from(jwt.parts[1] ?? "", Charset.base64url).toString(Charset.utf8));
  } catch {
    return refuse("claims");
  }
};
