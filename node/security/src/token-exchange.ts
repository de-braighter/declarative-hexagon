import { formEncodedOf } from "@de-braighter/hexagon-rest";
import { checkAccessToken, checkOptionalText, isBlank, javaTrimmedOf } from "./access-token.ts";
import { Charset } from "./charset.ts";
import { fetchAddressOf } from "./fetch-address.ts";
import { fail, JavaException } from "./java-exception.ts";
import { isJsonType } from "./json-type.ts";
import { jwtOf } from "./jwt-syntax.ts";
import { TIMEOUT_MILLISECONDS } from "./metadata.ts";
import { type NimbusObject, nimbusObjectOf, UnreadableJson } from "./nimbus-json.ts";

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

const HTTP_OK = 200;
const LOWEST_SUCCESS = 200;
const HIGHEST_SUCCESS = 299;
const POST = "POST";
/** Members that Nimbus's Tokens.parse reads as identifiers, which must not be blank where they are given. */
const IDENTIFIERS: readonly string[] = ["refresh_token", "device_secret"];

/**
 * The ID token for the code, or undefined where the provider refuses or answers none, as Nimbus's TokenRequest and
 * OIDCTokenResponse read it. Throws where the answer cannot be read.
 */
export const idTokenOf = async (exchange: Exchange): Promise<string | undefined> => {
  const answer = await fetch(fetchAddressOf(exchange.endpoint), {
    method: POST,
    headers: headersOf(exchange),
    body: formOf(fieldsOf(exchange)),
    signal: AbortSignal.timeout(TIMEOUT_MILLISECONDS),
  });
  const text = await answer.text();
  if (answer.status < LOWEST_SUCCESS || answer.status > HIGHEST_SUCCESS) {
    return undefined;
  }
  if (answer.status !== HTTP_OK) {
    fail(JavaException.parse, `The token endpoint answered ${answer.status}`);
  }
  if (!isJsonType(answer.headers.get("content-type"))) {
    fail(JavaException.parse, "The token endpoint answers no JSON");
  }
  return idTokenOfAnswer(answerObjectOf(text));
};

const answerObjectOf = (text: string): NimbusObject => {
  try {
    return nimbusObjectOf(text);
  } catch (error) {
    if (!(error instanceof UnreadableJson)) {
      throw error;
    }
    return fail(JavaException.parse, error.message);
  }
};

const idTokenOfAnswer = (answer: NimbusObject): string | undefined => {
  checkAccessToken(answer);
  for (const name of IDENTIFIERS) {
    checkOptionalText(answer, name);
    if (answer.get(name) !== undefined && answer.get(name) !== null && isBlank(answer.get(name))) {
      fail(JavaException.parse, name);
    }
  }
  checkOptionalText(answer, "id_token");
  const idToken = answer.get("id_token");
  if (typeof idToken !== "string") {
    return undefined;
  }
  // OIDCTokens.parse reads the token as a JWT before anyone checks it.
  jwtOf(javaTrimmedOf(idToken));
  return javaTrimmedOf(idToken);
};

/** Java's URLEncoder writes the parts of Basic, as Nimbus's ClientSecretBasic does. */
const headersOf = (exchange: Exchange): Record<string, string> => {
  const form = { "Content-Type": "application/x-www-form-urlencoded; charset=UTF-8" };
  if (exchange.authentication === Authentication.post) {
    return form;
  }
  const pair = `${formEncodedOf(exchange.client)}:${formEncodedOf(exchange.secret)}`;
  return { ...form, Authorization: `Basic ${Buffer.from(pair, Charset.utf8).toString(Charset.base64)}` };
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
