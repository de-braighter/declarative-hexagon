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
}

/** The variables of the environment that name a provider. */
export const SignInVariable = {
  issuer: "SIGN_IN_ISSUER",
  client: "SIGN_IN_CLIENT",
  secret: "SIGN_IN_SECRET",
  roles: "SIGN_IN_ROLES",
  address: "SIGN_IN_ADDRESS",
} as const;
export type SignInVariable = (typeof SignInVariable)[keyof typeof SignInVariable];

const PREFIX = "SIGN_IN_";
const LOCAL_HOST = /^(localhost|127\.0\.0\.1|\[::1\])$/;
const Scheme = { http: "http:", https: "https:" } as const;

/** The provider that the environment names, or undefined where it names none. An incomplete one is a mistake. */
export const providerOf = (
  environment: Readonly<Record<string, string | undefined>>,
): Provider | undefined => {
  if (!Object.keys(environment).some((name) => name.startsWith(PREFIX))) {
    return undefined;
  }
  const missing = Object.values(SignInVariable).filter((name) => (environment[name] ?? "").trim() === "");
  if (missing.length > 0) {
    throw new Error(`The sign-in needs ${missing.join(", ")}`);
  }
  const textOf = (name: SignInVariable): string => environment[name] ?? "";
  checkEncrypted(SignInVariable.issuer, textOf(SignInVariable.issuer));
  const address = checkedAddressOf(SignInVariable.address, textOf(SignInVariable.address));
  const own = `${address.protocol}//${address.host}`;
  if (textOf(SignInVariable.address) !== own || address.username !== "" || address.password !== "") {
    throw new Error(
      `${SignInVariable.address} must be an address without a path, such as https://expenses.example`,
    );
  }
  return {
    issuer: textOf(SignInVariable.issuer),
    client: textOf(SignInVariable.client),
    secret: textOf(SignInVariable.secret),
    roles: textOf(SignInVariable.roles),
    address: own,
  };
};

/** Whether people reach the application over https, so a cookie may be sent over it only. */
export const isEncrypted = (provider: Provider): boolean => provider.address.startsWith(`${Scheme.https}//`);

/** Without encryption, whoever listens could take over a session. On this machine nobody does. */
export const checkEncrypted = (name: string, address: string | undefined): void => {
  const url = address === undefined || !URL.canParse(address) ? undefined : new URL(address);
  const isLocal = url?.protocol === Scheme.http && LOCAL_HOST.test(url.hostname);
  if (url === undefined || url.hostname === "" || (!isLocal && url.protocol !== Scheme.https)) {
    throw new Error(`${name} must start with https://, or with http://localhost to try it`);
  }
};

const checkedAddressOf = (name: string, text: string): URL => {
  checkEncrypted(name, text);
  return new URL(text);
};
