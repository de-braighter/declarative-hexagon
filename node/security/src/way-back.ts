import { parsedUriOf, textOfEscapes } from "@de-braighter/hexagon-rest";

/**
 * What the provider says when it sends the person back, read as Nimbus's AuthenticationResponseParser reads it:
 * a state and an issuer where it names them, then an error or a code.
 */
export interface WayBack {
  readonly state?: string;
  readonly issuer?: string;
  /** The code of the provider's refusal, where it refused. */
  readonly error?: string;
  readonly code?: string;
}

/** Why the answer of the provider cannot be read at all. */
export class UnreadableWayBack extends Error {}

/** Java trims the signs up to the space, and a text of nothing else is blank. */
// biome-ignore lint/suspicious/noControlCharactersInRegex: Java's String.trim takes every sign up to U+0020.
const JAVA_TRIMMED = /^[\u0000-\u0020]+|[\u0000-\u0020]+$/g;
/** The signs that RFC 6749 allows in the code of an error. */
const ERROR_CODE = /^[\u0020\u0021\u0023-\u005B\u005D-\u007E]*$/;
/** A JWT is three parts, or five when it is encrypted. */
const JWT_PARTS: readonly number[] = [3, 5];

/** The answer that comes back to `callback` with this query, or a refusal where Nimbus could not read it. */
export const wayBackOf = (callback: string, query: string | undefined): WayBack => {
  // Java writes the query that it lacks as "null".
  const parsed = parsedUriOf(`${callback}?${query ?? "null"}`);
  if (parsed === undefined) {
    throw new UnreadableWayBack("IllegalArgumentException");
  }
  const parameters = parametersOf(parsed.fragment ?? parsed.query ?? "");
  const firstOf = (name: string): string | undefined => parameters.get(name)?.[0];
  if (firstOf("response") !== undefined) {
    return jwtAnswerOf(firstOf("response") ?? "");
  }
  const named = { ...identifierOf("state", firstOf("state")), ...identifierOf("issuer", firstOf("iss")) };
  if (!isBlank(firstOf("error"))) {
    return { ...named, error: errorCodeOf(firstOf("error") ?? "") };
  }
  checkJwt(firstOf("id_token"));
  if (parameters.has("access_token")) {
    checkAccessToken(firstOf);
  }
  return parameters.has("code") ? { ...named, code: identifierValueOf(firstOf("code")) } : named;
};

/** Parameters with their values in order, as Nimbus's URLUtils.parseParameters reads them. */
const parametersOf = (text: string): ReadonlyMap<string, readonly string[]> => {
  const valuesByName = new Map<string, string[]>();
  for (const pair of text
    .replace(JAVA_TRIMMED, "")
    .split("&")
    .filter((part) => part !== "")) {
    addParameter(valuesByName, pair);
  }
  return valuesByName;
};

/** A parameter that Java's URLDecoder cannot decode is left out, as Nimbus leaves it out. */
const addParameter = (valuesByName: Map<string, string[]>, pair: string): void => {
  const separator = pair.indexOf("=");
  try {
    const name = textOfEscapes(separator < 0 ? pair : pair.slice(0, separator), true);
    const value = separator < 0 ? "" : textOfEscapes(pair.slice(separator + 1), true);
    valuesByName.set(name, [...(valuesByName.get(name) ?? []), value]);
  } catch {
    return;
  }
};

const isBlank = (text: string | undefined): boolean =>
  text === undefined || text.replace(JAVA_TRIMMED, "") === "";

/** A state or an issuer of Nimbus: none where it is blank, else trimmed. */
const identifierOf = (name: "state" | "issuer", text: string | undefined): Partial<WayBack> =>
  isBlank(text) ? {} : { [name]: (text ?? "").replace(JAVA_TRIMMED, "") };

/** A code of Nimbus, which must not be blank. */
const identifierValueOf = (text: string | undefined): string => {
  if (isBlank(text)) {
    throw new UnreadableWayBack("IllegalArgumentException");
  }
  return (text ?? "").replace(JAVA_TRIMMED, "");
};

const errorCodeOf = (code: string): string => {
  if (!ERROR_CODE.test(code)) {
    throw new UnreadableWayBack("ParseException");
  }
  return code;
};

/** An answer secured as a JWT names no state that this sign-in could know, so it was started elsewhere. */
const jwtAnswerOf = (token: string): WayBack => {
  checkJwt(token);
  return {};
};

const checkJwt = (token: string | undefined): void => {
  if (token === undefined) {
    return;
  }
  const parts = token.split(".");
  const header = parts[0] ?? "";
  if (!JWT_PARTS.includes(parts.length) || !isJsonObjectWithAlgorithm(header)) {
    throw new UnreadableWayBack("ParseException");
  }
};

const isJsonObjectWithAlgorithm = (encoded: string): boolean => {
  try {
    const header: unknown = JSON.parse(Buffer.from(encoded, "base64url").toString("utf8"));
    return typeof header === "object" && header !== null && typeof Reflect.get(header, "alg") === "string";
  } catch {
    return false;
  }
};

const TOKEN_TYPES: readonly string[] = ["bearer", "dpop", "n_a"];

/** An access token in the answer must name its type, as Nimbus's AccessToken.parse needs it. */
const checkAccessToken = (firstOf: (name: string) => string | undefined): void => {
  const type = (firstOf("token_type") ?? "").toLowerCase();
  if (isBlank(firstOf("access_token")) || !TOKEN_TYPES.includes(type)) {
    throw new UnreadableWayBack("ParseException");
  }
};
