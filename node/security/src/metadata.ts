import { checkEncrypted, type Provider } from "./provider.ts";

/** How long the application waits for the provider, as Java's sign-in does. */
export const TIMEOUT_MILLISECONDS = 5_000;

const WELL_KNOWN = "/.well-known/openid-configuration";
const HTTP_OK = 200;
/** The path and the query of an address as java.net.URL reads them: its path is empty after a bare host. */
const JAVA_URL_PARTS = /^[^:]*:\/\/[^/?#]*([^?#]*)(?:\?([^#]*))?/;
const SUBJECT_TYPES: readonly string[] = ["public", "pairwise"];

/** What the provider says of itself at its address, as far as the sign-in needs it. */
export interface Metadata {
  readonly issuer: string;
  readonly authorizationEndpoint: string;
  readonly tokenEndpoint: string;
  readonly keysAddress: string;
  readonly endSessionEndpoint?: string;
  /** The signatures it says that it makes ID tokens with; absent if it does not say. */
  readonly signatures?: readonly string[];
  /** How it lets an application prove itself at its token endpoint; absent if it does not say. */
  readonly authenticationMethods?: readonly string[];
  /** Whether it names itself in the answer that brings the person back. */
  readonly namesItselfInTheAnswer: boolean;
}

/**
 * Asks the provider how it works, so a wrong address is found at the start. Throws with a text that names the
 * provider and never the secret, as Java's OpenIdSignIn does.
 */
export const metadataOf = async (provider: Provider): Promise<Metadata> => {
  const own = provider.issuer;
  const metadata = await readMetadata(own).catch((error: unknown) => {
    throw new Error(`The provider ${own} does not answer as one of OpenID Connect: ${messageOf(error)}`);
  });
  try {
    checkEncrypted("its authorization_endpoint", metadata.authorizationEndpoint);
    checkEncrypted("its token_endpoint", metadata.tokenEndpoint);
    checkEncrypted("its jwks_uri", metadata.keysAddress);
    if (metadata.endSessionEndpoint !== undefined) {
      checkEncrypted("its end_session_endpoint", metadata.endSessionEndpoint);
    }
  } catch (error) {
    throw new Error(`The provider ${own} cannot be used: ${messageOf(error)}`);
  }
  return metadata;
};

const messageOf = (error: unknown): string => (error instanceof Error ? error.message : String(error));

/** Where the provider describes itself, as Nimbus's OIDCProviderMetadata.resolveURL finds it. */
const configurationAddressOf = (issuer: string): string => {
  const [, path = "", query] = JAVA_URL_PARTS.exec(issuer) ?? [];
  if (query !== undefined && query.trim() !== "") {
    throw new Error("The issuer must not contain a query component");
  }
  return path.endsWith("/") ? `${issuer}${WELL_KNOWN.slice(1)}` : `${issuer}${WELL_KNOWN}`;
};

const readMetadata = async (issuer: string): Promise<Metadata> => {
  const address = configurationAddressOf(issuer);
  const answer = await fetch(address, { signal: AbortSignal.timeout(TIMEOUT_MILLISECONDS) });
  if (answer.status !== HTTP_OK) {
    throw new Error(
      `Couldn't download OpenID Provider metadata from ${address}: Status code ${answer.status}`,
    );
  }
  const document: unknown = JSON.parse(await answer.text());
  if (typeof document !== "object" || document === null || Array.isArray(document)) {
    throw new Error("The provider describes itself in no JSON object");
  }
  const entries = new Map(Object.entries(document));
  const named = textAt(entries, "issuer")?.trim();
  if (named === undefined || named === "") {
    throw new Error("Missing JSON object member with key issuer");
  }
  const subjectTypes = textsAt(entries, "subject_types_supported");
  if (subjectTypes === undefined || !subjectTypes.every((type) => SUBJECT_TYPES.includes(type))) {
    throw new Error("Invalid or missing subject_types_supported");
  }
  if (named !== issuer.trim()) {
    throw new Error(`The returned issuer doesn't match the expected: ${named}`);
  }
  return metadataOfEntries(entries, issuer);
};
const metadataOfEntries = (entries: ReadonlyMap<string, unknown>, issuer: string): Metadata => {
  const endSession = textAt(entries, "end_session_endpoint");
  const signatures = textsAt(entries, "id_token_signing_alg_values_supported");
  const methods = textsAt(entries, "token_endpoint_auth_methods_supported");
  return {
    issuer,
    authorizationEndpoint: textAt(entries, "authorization_endpoint") ?? "",
    tokenEndpoint: textAt(entries, "token_endpoint") ?? "",
    keysAddress: textAt(entries, "jwks_uri") ?? "",
    ...(endSession === undefined ? {} : { endSessionEndpoint: endSession }),
    ...(signatures === undefined ? {} : { signatures }),
    ...(methods === undefined ? {} : { authenticationMethods: methods }),
    namesItselfInTheAnswer: entries.get("authorization_response_iss_parameter_supported") === true,
  };
};

const textAt = (entries: ReadonlyMap<string, unknown>, name: string): string | undefined => {
  const value = entries.get(name);
  return typeof value === "string" ? value : undefined;
};

const textsAt = (entries: ReadonlyMap<string, unknown>, name: string): readonly string[] | undefined => {
  const value = entries.get(name);
  return Array.isArray(value) && value.every((item) => typeof item === "string") ? value : undefined;
};
