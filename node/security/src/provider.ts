import { type ParsedUri, parsedUriOf } from "@de-braighter/hexagon-schemas";
import { isJavaBlank } from "./java-text.ts";
import { type Programs, programsOf } from "./programs.ts";

/**
 * Where persons sign in, and how this application is known there, as Java's Provider. All of it belongs to the
 * place where the application runs, so it comes from the environment and never from the files of the application.
 */
export interface Provider {
  /** The address of the provider, as it calls itself, written as the environment writes it. */
  readonly issuer: string;
  /** The name of this application at the provider. */
  readonly client: string;
  /** What proves that a request comes from this application. */
  readonly secret: string;
  /** The claim of the ID token that holds the roles, such as realm_access.roles. */
  readonly roles: string;
  /** Where people reach this application, such as https://expenses.example, without a path. */
  readonly address: string;
  /** The roles of each program that may act in its own name, by its name at the provider. */
  readonly programs: Programs;
}

/** The variables of the environment that name a provider. */
export const SignInVariable = {
  issuer: "SIGN_IN_ISSUER",
  client: "SIGN_IN_CLIENT",
  secret: "SIGN_IN_SECRET",
  roles: "SIGN_IN_ROLES",
  address: "SIGN_IN_ADDRESS",
  programs: "SIGN_IN_PROGRAMS",
} as const;
export type SignInVariable = (typeof SignInVariable)[keyof typeof SignInVariable];

/** Without it, no program acts in its own name. */
const OPTIONAL: readonly SignInVariable[] = [SignInVariable.programs];
const PREFIX = "SIGN_IN_";
const LOCAL_HOST = /^(localhost|127\.0\.0\.1|\[::1\])$/;
const Scheme = { http: "http", https: "https" } as const;

/** The provider that the environment names, or undefined where it names none. An incomplete one is a mistake. */
export const providerOf = (
  environment: Readonly<Record<string, string | undefined>>,
): Provider | undefined => {
  if (!Object.keys(environment).some((name) => name.startsWith(PREFIX))) {
    return undefined;
  }
  const missing = Object.values(SignInVariable).filter(
    (name) => !OPTIONAL.includes(name) && isJavaBlank(environment[name] ?? ""),
  );
  if (missing.length > 0) {
    throw new Error(`The sign-in needs ${missing.join(", ")}`);
  }
  const textOf = (name: SignInVariable): string => environment[name] ?? "";
  const issuer = uriOf(SignInVariable.issuer, textOf(SignInVariable.issuer));
  const address = uriOf(SignInVariable.address, textOf(SignInVariable.address));
  const programs = programsOf(SignInVariable.programs, textOf(SignInVariable.programs));
  checkEncrypted(SignInVariable.issuer, issuer);
  checkEncrypted(SignInVariable.address, address);
  // java.net.URI's getAuthority decodes an escape, so an authority with one is not the address as written.
  const isBare =
    textOf(SignInVariable.address) === `${address.scheme}://${address.authority}` &&
    !textOf(SignInVariable.address).includes("%");
  if (!isBare || address.userInfo !== undefined) {
    throw new Error(
      `${SignInVariable.address} must be an address without a path, such as https://expenses.example`,
    );
  }
  return {
    issuer: textOf(SignInVariable.issuer),
    client: textOf(SignInVariable.client),
    secret: textOf(SignInVariable.secret),
    roles: textOf(SignInVariable.roles),
    address: textOf(SignInVariable.address),
    programs,
  };
};

/** The address as java.net.URI reads it; URI.create refuses what it cannot read. */
const uriOf = (name: string, text: string): ParsedUri => {
  const uri = parsedUriOf(text);
  if (uri === undefined) {
    throw new Error(`${name} is no address: ${text}`);
  }
  return uri;
};

/** Whether people reach the application over https, so a cookie may be sent over it only. */
export const isEncrypted = (provider: Provider): boolean => provider.address.startsWith(`${Scheme.https}:`);

/** The host and port that people name to reach the application, as URI.getAuthority gives them. */
export const authorityOf = (address: string): string => parsedUriOf(address)?.authority ?? "";

/** Without encryption, whoever listens could take over a session. On this machine nobody does. */
export const checkEncrypted = (name: string, address: ParsedUri | string | undefined): void => {
  const uri = typeof address === "string" ? parsedUriOf(address) : address;
  const host = uri?.host;
  const isLocal = uri?.scheme === Scheme.http && host !== undefined && LOCAL_HOST.test(host);
  if (host === undefined || (!isLocal && uri?.scheme !== Scheme.https)) {
    throw new Error(`${name} must start with https://, or with http://localhost to try it`);
  }
};
