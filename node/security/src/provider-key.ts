import { createPublicKey, X509Certificate } from "node:crypto";
import { Charset } from "./charset.ts";
import { JavaNumber } from "./java-text.ts";
import type { NimbusJson, NimbusObject } from "./nimbus-json.ts";

/** One key of the provider as JSON Web Key, its members as texts. */
export type Key = Readonly<Record<string, string>>;

const KeyUse = { signature: "sig", encryption: "enc" } as const;

/** The members that Nimbus's JWK.parse reads of every key, by their type, and the members of each type of key. */
const COMMON_TEXTS: readonly string[] = ["kid", "alg", "x5u", "x5t", "x5t#S256"];
const DATES: readonly string[] = ["exp", "nbf", "iat"];
const TEXTS_OF_TYPE: Readonly<Record<string, readonly string[]>> = {
  RSA: ["n", "e", "d", "p", "q", "dp", "dq", "qi"],
  EC: ["crv", "x", "y", "d"],
  oct: ["k"],
  OKP: ["crv", "x", "d"],
};
const REQUIRED_OF_TYPE: Readonly<Record<string, readonly string[]>> = {
  RSA: ["n", "e"],
  EC: ["crv", "x", "y"],
  oct: ["k"],
  OKP: ["crv", "x"],
};
const OPERATIONS_OF_USE: Readonly<Record<string, readonly string[]>> = {
  [KeyUse.signature]: ["sign", "verify"],
  [KeyUse.encryption]: ["encrypt", "decrypt", "wrapKey", "unwrapKey"],
};
const OPERATIONS: readonly string[] = [
  "sign",
  "verify",
  "encrypt",
  "decrypt",
  "wrapKey",
  "unwrapKey",
  "deriveKey",
  "deriveBits",
];
/** The curves whose points Nimbus checks; it takes a key of any other curve as it stands. */
const CHECKED_CURVES: readonly string[] = ["P-256", "P-384", "P-521", "secp256k1"];

/**
 * The keys of a JWK set as Nimbus's JWKSet.parse reads them: a key of a type it does not know is left out, and
 * one key that it cannot read refuses them all.
 */
export const keysOfSet = (set: NimbusObject): readonly Key[] => {
  const keys = set.get("keys");
  if (!Array.isArray(keys)) {
    throw new Error("The keys of the provider name no list of keys");
  }
  return keys.map(keyOf).filter((key): key is Key => key !== undefined);
};

const keyOf = (value: NimbusJson): Key | undefined => {
  if (!(value instanceof Map)) {
    throw new Error("A key of the provider is no object");
  }
  const type = value.get("kty");
  if (typeof type !== "string") {
    throw new Error("A key of the provider names no type");
  }
  const members = TEXTS_OF_TYPE[type];
  if (members === undefined) {
    return undefined;
  }
  checkCommonMembers(value);
  const key = textsOf(value, ["kty", "use", ...COMMON_TEXTS, ...members]);
  if (!(REQUIRED_OF_TYPE[type] ?? []).every((name) => name in key)) {
    throw new Error(`A key of type ${type} lacks a member it must have`);
  }
  checkCurve(key);
  checkChain(value.get("x5c") ?? null, key);
  return key;
};

/** The members that are texts where they stand; any other value but null refuses the key. */
const textsOf = (value: NimbusObject, names: readonly string[]): Key => {
  const texts: Record<string, string> = {};
  for (const name of names) {
    addText(texts, name, textAt(value, name));
  }
  return texts;
};

const addText = (texts: Record<string, string>, name: string, text: string | undefined): void => {
  if (text !== undefined) {
    texts[name] = text;
  }
};

const textAt = (value: NimbusObject, name: string): string | undefined => {
  const member = value.get(name) ?? null;
  if (member !== null && typeof member !== "string") {
    throw new Error(`The member ${name} of a key of the provider is no text`);
  }
  return member ?? undefined;
};

const checkCommonMembers = (value: NimbusObject): void => {
  const use = textAt(value, "use");
  if (use !== undefined && use.trim() === "") {
    throw new Error("The use of a key of the provider is blank");
  }
  for (const name of DATES) {
    const date = value.get(name) ?? null;
    if (date !== null && !(date instanceof JavaNumber)) {
      throw new Error(`The member ${name} of a key of the provider is no number`);
    }
  }
  const revoked = value.get("revoked") ?? null;
  if (revoked !== null && !(revoked instanceof Map)) {
    throw new Error("The revocation of a key of the provider is no object");
  }
  checkOperations(use, value.get("key_ops") ?? null);
};

/** Nimbus's KeyUseAndOpsConsistency: the operations of a key must lie within its use, where it names both. */
const checkOperations = (use: string | undefined, listed: NimbusJson): void => {
  if (listed === null) {
    return;
  }
  if (
    !Array.isArray(listed) ||
    !listed.every((operation) => operation === null || typeof operation === "string")
  ) {
    throw new Error("The operations of a key of the provider are no list of texts");
  }
  const operations = listed.filter((operation): operation is string => operation !== null);
  if (!operations.every((operation) => OPERATIONS.includes(operation))) {
    throw new Error("A key of the provider names an operation that is not known");
  }
  const allowed = use === undefined ? undefined : OPERATIONS_OF_USE[use];
  if (allowed !== undefined && !operations.every((operation) => allowed.includes(operation))) {
    throw new Error("The use and the operations of a key of the provider do not agree");
  }
};

const checkCurve = (key: Key): void => {
  if (key.kty !== "EC" || !CHECKED_CURVES.includes(key.crv ?? "")) {
    return;
  }
  try {
    createPublicKey({
      key: { kty: key.kty, crv: key.crv ?? "", x: key.x ?? "", y: key.y ?? "" },
      format: "jwk",
    });
  } catch {
    throw new Error("The point of a key of the provider is not on its curve");
  }
};

/** Nimbus reads each certificate of x5c, and the first must hold the very key. */
const checkChain = (chain: NimbusJson, key: Key): void => {
  if (chain === null) {
    return;
  }
  if (!Array.isArray(chain)) {
    throw new Error("The certificates of a key cannot be read");
  }
  const first = chain.map(certificateOf)[0];
  if (first === undefined) {
    return;
  }
  const held = first.publicKey.export({ format: "jwk" });
  if (held.n !== key.n || held.e !== key.e || held.x !== key.x || held.y !== key.y) {
    throw new Error("The first certificate of a key holds another key");
  }
};

const certificateOf = (encoded: NimbusJson): X509Certificate => {
  if (typeof encoded !== "string" || !/^[A-Za-z0-9+/]*={0,2}$/.test(encoded)) {
    throw new Error("A certificate of a key cannot be read");
  }
  return new X509Certificate(Buffer.from(encoded, Charset.base64));
};
