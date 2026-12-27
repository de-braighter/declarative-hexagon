import { textOfEscapes } from "@de-braighter/hexagon-rest";
import { parsedUriOf } from "@de-braighter/hexagon-schemas";
import { checkAccessToken, isBlank, javaTrimmedOf } from "./access-token.ts";
import { JavaException, JavaFailure } from "./java-exception.ts";
import { claimsOfSigned, JwtKind, jwtOf } from "./jwt-syntax.ts";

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
export class UnreadableWayBack extends JavaFailure {}

/** The signs that RFC 6749 allows in the code of an error. */
const ERROR_CODE = /^[\u0020\u0021\u0023-\u005B\u005D-\u007E]*$/;

/** The answer that comes back to `callback` with this query, or a refusal where Nimbus could not read it. */
export const wayBackOf = (callback: string, query: string | undefined): WayBack => {
  // Java writes the query that it lacks as "null".
  const parsed = parsedUriOf(`${callback}?${query ?? "null"}`);
  if (parsed === undefined) {
    throw new UnreadableWayBack(JavaException.illegalArgument, "not an address");
  }
  try {
    return wayBackOfParameters(parametersOf(parsed.fragment ?? parsed.query ?? ""));
  } catch (error) {
    if (error instanceof JavaFailure) {
      throw new UnreadableWayBack(error.javaName, error.message);
    }
    throw error;
  }
};

/** The way back as Nimbus's AuthenticationResponseParser takes it apart: an error, an answer as a JWT, or a code. */
const wayBackOfParameters = (parameters: ReadonlyMap<string, readonly string[]>): WayBack => {
  const firstOf = (name: string): string | undefined => parameters.get(name)?.[0];
  const named = { ...identifierOf("state", firstOf("state")), ...identifierOf("issuer", firstOf("iss")) };
  if (!isBlank(firstOf("error"))) {
    return firstOf("response") === undefined
      ? { ...named, error: errorCodeOf(firstOf("error") ?? "") }
      : jwtAnswerOf(firstOf("response") ?? "", false);
  }
  if (firstOf("response") !== undefined) {
    return jwtAnswerOf(firstOf("response") ?? "", !isBlank(firstOf("response")));
  }
  const idToken = firstOf("id_token");
  if (idToken !== undefined) {
    jwtOf(idToken);
  }
  if (parameters.has("access_token")) {
    checkAccessToken(new Map([...parameters].map(([name, values]) => [name, values[0] ?? ""])));
  }
  return parameters.has("code") ? { ...named, code: identifierValueOf(firstOf("code")) } : named;
};

/** Parameters with their values in order, as Nimbus's URLUtils.parseParameters reads them. */
const parametersOf = (text: string): ReadonlyMap<string, readonly string[]> => {
  const valuesByName = new Map<string, string[]>();
  for (const pair of javaTrimmedOf(text)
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

/** A state or an issuer of Nimbus: none where it is blank, else trimmed. */
const identifierOf = (name: "state" | "issuer", text: string | undefined): Partial<WayBack> =>
  isBlank(text) ? {} : { [name]: javaTrimmedOf(text ?? "") };

/** A code of Nimbus, which must not be blank. */
const identifierValueOf = (text: string | undefined): string => {
  if (isBlank(text)) {
    throw new UnreadableWayBack(JavaException.illegalArgument, "blank code");
  }
  return javaTrimmedOf(text ?? "");
};

const errorCodeOf = (code: string): string => {
  if (!ERROR_CODE.test(code)) {
    throw new UnreadableWayBack(JavaException.parse, "error code");
  }
  return code;
};

/**
 * An answer secured as a JWT names no state that this sign-in could know, so it was started elsewhere. Where it
 * stands alone, Nimbus first looks into its claims for an error, which an unsecured one must not hold.
 * @param isLookedInto whether Nimbus reads its claims
 */
const jwtAnswerOf = (token: string, isLookedInto: boolean): WayBack => {
  const jwt = jwtOf(token);
  if (isLookedInto && jwt.kind !== JwtKind.encrypted) {
    claimsOfSigned(jwt);
  }
  return {};
};
