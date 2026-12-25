import { javaMessageOf } from "./java-exception.ts";
import { isJsonType } from "./json-type.ts";
import { type NimbusObject, nimbusObjectOf } from "./nimbus-json.ts";
import { checkEncrypted, type Provider } from "./provider.ts";
import { answerOf } from "./provider-call.ts";

/** How long the application waits for the provider, as Java's sign-in does. */
export { TIMEOUT_MILLISECONDS } from "./provider-call.ts";

const WELL_KNOWN = "/.well-known/openid-configuration";
const HTTP_OK = 200;
/** The path and the query of an address as java.net.URL reads them: its path is empty after a bare host. */
const JAVA_URL_PARTS = /^[^:]*:\/\/[^/?#]*([^?#]*)(?:\?([^#]*))?/;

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
  const metadata = await readMetadata(own).catch(refuseAsSilent(own));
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

/** A provider whose description cannot be read is named with Java's words for the failure. */
const refuseAsSilent =
  (issuer: string) =>
  (error: unknown): never => {
    throw new Error(
      `The provider ${issuer} does not answer as one of OpenID Connect: ${javaMessageOf(error)}`,
    );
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
  const answer = await answerOf(address);
  if (answer.status !== HTTP_OK) {
    throw new Error(
      `Couldn't download OpenID Provider metadata from ${address}: Status code ${answer.status}`,
    );
  }
  checkJsonType(answer.headers.get("content-type"));
  const members = nimbusObjectOf(new TextDecoder().decode(answer.body));
  const named = issuerOf(members);
  if (named !== issuer) {
    throw new Error(`The returned issuer doesn't match the expected: ${named}`);
  }
  return metadataOfMembers(members, named);
};

/** Java's ProviderDocument reads only these members, each by its type, and leaves every other alone. */
const metadataOfMembers = (members: NimbusObject, issuer: string): Metadata => {
  // An endpoint that is absent is empty here, so it is refused as no address of https, as in Java.
  const authorization = textAt(members, "authorization_endpoint");
  const token = textAt(members, "token_endpoint");
  const keys = textAt(members, "jwks_uri");
  const endSession = textAt(members, "end_session_endpoint");
  const signatures = textsAt(members, "id_token_signing_alg_values_supported");
  const methods = textsAt(members, "token_endpoint_auth_methods_supported");
  return {
    issuer,
    authorizationEndpoint: authorization ?? "",
    tokenEndpoint: token ?? "",
    keysAddress: keys ?? "",
    ...(endSession === undefined ? {} : { endSessionEndpoint: endSession }),
    ...(signatures === undefined ? {} : { signatures }),
    ...(methods === undefined ? {} : { authenticationMethods: methods }),
    namesItselfInTheAnswer: flagAt(members, "authorization_response_iss_parameter_supported"),
  };
};

const issuerOf = (members: NimbusObject): string => {
  if (!members.has("issuer")) {
    throw new Error("Missing JSON object member with key issuer");
  }
  if (members.get("issuer") === null) {
    throw new Error("JSON object member with key issuer has null value");
  }
  return textAt(members, "issuer") ?? "";
};

/** As Nimbus's HTTPMessage.ensureEntityContentType names it, which reads only the type of the header. */
const checkJsonType = (contentType: string | null): void => {
  if (contentType === null) {
    throw new Error("Missing HTTP Content-Type header");
  }
  if (!isJsonType(contentType)) {
    const found = contentType.split(";")[0]?.trim() ?? "";
    throw new Error(
      `The HTTP Content-Type header must be application/json or have the +json suffix, received ${found}`,
    );
  }
};

const unexpected = (name: string): Error =>
  new Error(`Unexpected type of JSON object member with key ${name}`);

/** Undefined where the member is absent or null. */
const textAt = (members: NimbusObject, name: string): string | undefined => {
  const value = members.get(name);
  if (value === undefined || value === null || typeof value === "string") {
    return value ?? undefined;
  }
  throw unexpected(name);
};

/** Undefined where the member is absent or null; an entry of null is left out. */
const textsAt = (members: NimbusObject, name: string): readonly string[] | undefined => {
  const value = members.get(name);
  if (value === undefined || value === null) {
    return undefined;
  }
  if (!Array.isArray(value)) {
    throw unexpected(name);
  }
  if (!value.every((item) => item === null || typeof item === "string")) {
    throw new Error(`JSON object member with key ${name} is not an array of strings`);
  }
  return value.filter((item): item is string => typeof item === "string");
};

const flagAt = (members: NimbusObject, name: string): boolean => {
  const value = members.get(name);
  if (value === undefined || value === null || typeof value === "boolean") {
    return value === true;
  }
  throw unexpected(name);
};
