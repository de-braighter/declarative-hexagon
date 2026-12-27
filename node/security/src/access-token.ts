import { parsedUriOf } from "@de-braighter/hexagon-schemas";
import { fail, JavaException } from "./java-exception.ts";
import { isJavaBlank, JavaNumber } from "./java-text.ts";
import type { NimbusJson, NimbusObject } from "./nimbus-json.ts";

/** The types of access token that Nimbus's AccessToken.parse knows, compared without case. */
const TOKEN_TYPES: readonly string[] = ["bearer", "dpop", "n_a"];
/** What Java's String.trim takes. */
// biome-ignore lint/suspicious/noControlCharactersInRegex: Java's String.trim takes every sign up to U+0020.
const JAVA_TRIMMED = /^[\u0000-\u0020]+|[\u0000-\u0020]+$/g;
const JAVA_LONG = /^[+-]?\d+$/;
const LONG_MAX = 9_223_372_036_854_775_807n;
const LONG_MIN = -9_223_372_036_854_775_808n;

const refuse = (what: string): never => fail(JavaException.parse, what);

/** Whether Nimbus's StringUtils.isBlank holds the value blank: no text, or one of white space alone. */
export const isBlank = (value: NimbusJson | undefined): boolean =>
  typeof value !== "string" || isJavaBlank(value);

export const javaTrimmedOf = (text: string): string => text.replace(JAVA_TRIMMED, "");

/**
 * Checks the members of an access token as Nimbus's AccessToken.parse and AccessTokenParseUtils read them, in an
 * answer of the token endpoint or in the way back. Throws what it cannot read.
 */
export const checkAccessToken = (members: NimbusObject): void => {
  const type = members.get("token_type");
  if (isBlank(type) || !TOKEN_TYPES.includes(javaTrimmedOf(String(type)).toLowerCase())) {
    refuse("token_type");
  }
  if (isBlank(members.get("access_token"))) {
    refuse("access_token");
  }
  if (members.has("expires_in")) {
    checkLifetime(members.get("expires_in") ?? null);
  }
  checkOptionalText(members, "scope");
  if (members.has("authorization_details") && members.get("authorization_details") !== null) {
    checkAuthorizationDetails(members.get("authorization_details") ?? null);
  }
  const issuedType = members.get("issued_token_type");
  checkOptionalText(members, "issued_token_type");
  if (typeof issuedType === "string" && parsedUriOf(issuedType) === undefined) {
    refuse("issued_token_type");
  }
};

/** A text where the member is given; null counts as absent. */
export const checkOptionalText = (members: NimbusObject, name: string): void => {
  const value = members.get(name);
  if (value !== undefined && value !== null && typeof value !== "string") {
    refuse(name);
  }
};

const checkLifetime = (lifetime: NimbusJson): void => {
  if (lifetime instanceof JavaNumber) {
    if (Math.trunc(lifetime.value) < 0) {
      refuse("expires_in");
    }
    return;
  }
  const text = typeof lifetime === "string" ? lifetime : "";
  if (isBlank(lifetime) || !JAVA_LONG.test(text) || BigInt(text) > LONG_MAX || BigInt(text) < LONG_MIN) {
    refuse("expires_in");
  }
};

/** A list of objects, each with a type, as Nimbus's AuthorizationDetail.parseList reads them. */
const checkAuthorizationDetails = (details: NimbusJson): void => {
  const listed: readonly NimbusJson[] = Array.isArray(details) ? details : refuse("authorization_details");
  for (const detail of listed) {
    if (!(detail instanceof Map) || isBlank(detail.get("type"))) {
      refuse("authorization_details");
    }
  }
};
