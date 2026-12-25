import { formEncodedOf } from "@de-braighter/hexagon-rest";
import { TIMEOUT_MILLISECONDS } from "./metadata.ts";

/** How this application proves itself at the token endpoint, as the provider says it lets it. */
export const Authentication = { basic: "client_secret_basic", post: "client_secret_post" } as const;
export type Authentication = (typeof Authentication)[keyof typeof Authentication];

/** What the token endpoint is asked with: the code, where it came back to, and the proof of PKCE. */
export interface Exchange {
  readonly endpoint: string;
  readonly authentication: Authentication;
  readonly client: string;
  readonly secret: string;
  readonly code: string;
  readonly callback: string;
  readonly verifier: string;
}

const JSON_TYPE = "application/json";
const TOKEN_TYPES: readonly string[] = ["bearer", "dpop", "n_a"];

/**
 * The ID token for the code, or undefined where the provider refuses or answers none, as Nimbus's TokenRequest and
 * OIDCTokenResponse read it. Throws where the answer cannot be read.
 */
export const idTokenOf = async (exchange: Exchange): Promise<string | undefined> => {
  const answer = await fetch(exchange.endpoint, {
    method: "POST",
    headers: headersOf(exchange),
    body: formOf(fieldsOf(exchange)),
    signal: AbortSignal.timeout(TIMEOUT_MILLISECONDS),
  });
  const text = await answer.text();
  if (!answer.ok) {
    return undefined;
  }
  const type = (answer.headers.get("content-type") ?? "").split(";")[0]?.trim().toLowerCase();
  if (type !== JSON_TYPE) {
    throw new Error("The token endpoint answers no JSON");
  }
  return idTokenOfAnswer(JSON.parse(text));
};

const idTokenOfAnswer = (answer: unknown): string | undefined => {
  const memberOf = (name: string): unknown =>
    typeof answer === "object" && answer !== null && !Array.isArray(answer)
      ? Reflect.get(answer, name)
      : undefined;
  const access = memberOf("access_token");
  const type = memberOf("token_type");
  if (typeof access !== "string" || access.trim() === "" || typeof type !== "string" || !isKnownType(type)) {
    throw new Error("The token endpoint answers no access token");
  }
  const idToken = memberOf("id_token");
  if (idToken !== undefined && idToken !== null && typeof idToken !== "string") {
    throw new Error("The token endpoint answers an ID token that is no text");
  }
  return idToken ?? undefined;
};

const isKnownType = (type: string): boolean => TOKEN_TYPES.includes(type.toLowerCase());

/** Java's URLEncoder writes the parts of Basic, as Nimbus's ClientSecretBasic does. */
const headersOf = (exchange: Exchange): Record<string, string> => {
  const form = { "Content-Type": "application/x-www-form-urlencoded; charset=UTF-8" };
  if (exchange.authentication === Authentication.post) {
    return form;
  }
  const pair = `${formEncodedOf(exchange.client)}:${formEncodedOf(exchange.secret)}`;
  return { ...form, Authorization: `Basic ${Buffer.from(pair, "utf8").toString("base64")}` };
};

/** A form, as Nimbus's URLUtils.serializeParameters writes it. */
export const formOf = (fields: Readonly<Record<string, string>>): string =>
  Object.entries(fields)
    .map(([name, value]) => `${formEncodedOf(name)}=${formEncodedOf(value)}`)
    .join("&");

const fieldsOf = (exchange: Exchange): Record<string, string> => {
  const grant = {
    grant_type: "authorization_code",
    code: exchange.code,
    redirect_uri: exchange.callback,
    code_verifier: exchange.verifier,
  };
  return exchange.authentication === Authentication.post
    ? { ...grant, client_id: exchange.client, client_secret: exchange.secret }
    : grant;
};
