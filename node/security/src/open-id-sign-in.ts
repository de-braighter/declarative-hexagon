import { createHash, randomBytes } from "node:crypto";
import { HttpStatus, type Person } from "@de-braighter/hexagon-flow";
import {
  backOf,
  bringsToken,
  cookieOf,
  type Request,
  type SignIn,
  type SignInAnswer,
  SignInPath,
  START_PAGE,
} from "@de-braighter/hexagon-rest";
import { agentOf, bearerOf } from "./agent.ts";
import { Charset, Digest } from "./charset.ts";
import { cookieTextOf } from "./cookie-text.ts";
import { finishOf, type Started } from "./finish.ts";
import { SIGNATURES } from "./id-token.ts";
import { keptOf } from "./kept.ts";
import { keySetOf } from "./key-set.ts";
import { type Metadata, metadataOf } from "./metadata.ts";
import { isEncrypted, type Provider } from "./provider.ts";
import { providerAddressOf } from "./provider-address.ts";
import { sealedOf } from "./sealed.ts";
import type { SignInState } from "./sign-in-state.ts";
import { Authentication } from "./token-exchange.ts";

const CALLBACK = `${SignInPath.in}/callback`;
const MINUTE = 60_000;
const HOUR = 60 * MINUTE;
const TO_SIGN_IN = 10 * MINUTE;
const A_DAY_OF_WORK = 10 * HOUR;
const A_BREAK = HOUR;
const MAX_USED = 10_000;
const MAX_SESSIONS = 100_000;
const RANDOM_BYTES = 32;
const MILLISECONDS_PER_SECOND = 1_000;
const Method = { get: "GET", post: "POST" } as const;

/**
 * Signs persons in at a provider of OpenID Connect, by the authorization code flow with PKCE, as Java's
 * OpenIdSignIn. The browser only ever gets the number of a session, and no token. Asks the provider how it works
 * first, so a wrong address is found at the start.
 */
export const openIdSignInOf = async (provider: Provider, now: () => number = Date.now): Promise<SignIn> => {
  const metadata = await metadataOf(provider);
  const state = signInStateOf(provider, metadata, now);
  return {
    address: provider.address,
    paths: new Set([SignInPath.in, CALLBACK, SignInPath.out]),
    issuer: metadata.issuer,
    personOf: (request) =>
      bringsToken(request)
        ? bearerOf(state, request)
        : state.sessions.find(cookieOf(request, state.sessionCookie)),
    agentOf: (request) => agentOf(state, request),
    answerOf: (request) => answerOf(state, request),
  };
};

const signInStateOf = (provider: Provider, metadata: Metadata, now: () => number): SignInState => {
  const offered = SIGNATURES.filter((signature) => metadata.signatures?.includes(signature) ?? true);
  if (offered.length === 0) {
    throw new Error(`The provider ${provider.issuer} offers no signature with a key of its own`);
  }
  const methods = metadata.authenticationMethods;
  // A browser takes a cookie with this prefix from this very host only, never from a neighbour.
  const prefix = isEncrypted(provider) ? "__Host-" : "";
  return {
    provider,
    metadata,
    signatures: offered,
    keys: keySetOf(metadata.keysAddress, now),
    authentication:
      methods === undefined || methods.includes(Authentication.basic)
        ? Authentication.basic
        : Authentication.post,
    started: sealedOf(TO_SIGN_IN, now),
    used: keptOf<boolean>(
      { lifeMilliseconds: TO_SIGN_IN, idleMilliseconds: TO_SIGN_IN, limit: MAX_USED },
      now,
    ),
    sessions: keptOf<Person>(
      { lifeMilliseconds: A_DAY_OF_WORK, idleMilliseconds: A_BREAK, limit: MAX_SESSIONS },
      now,
    ),
    callback: `${provider.address}${CALLBACK}`,
    startCookie: `${prefix}sign-in`,
    sessionCookie: `${prefix}session`,
    now,
  };
};

const answerOf = (state: SignInState, request: Request): SignInAnswer | Promise<SignInAnswer> => {
  const method = request.path === SignInPath.out ? Method.post : Method.get;
  if (request.method !== method) {
    return { status: HttpStatus.methodNotAllowed, headers: { Allow: method } };
  }
  if (request.path === SignInPath.in) {
    return startOf(state, request);
  }
  return request.path === CALLBACK ? finishOf(state, request) : leaveOf(state, request);
};

const randomOf = (): string => randomBytes(RANDOM_BYTES).toString(Charset.base64url);

const startOf = (state: SignInState, request: Request): SignInAnswer => {
  const mine: Started = { state: randomOf(), nonce: randomOf(), verifier: randomOf(), back: backOf(request) };
  const challenge = createHash(Digest.sha256).update(mine.verifier).digest(Charset.base64url);
  const fields = {
    response_type: "code",
    client_id: state.provider.client,
    redirect_uri: state.callback,
    scope: "openid profile",
    state: mine.state,
    nonce: mine.nonce,
    code_challenge: challenge,
    code_challenge_method: "S256",
  };
  const sealed = state.started.seal([mine.state, mine.nonce, mine.verifier, mine.back].join("\n"));
  return {
    status: HttpStatus.seeOther,
    headers: {
      Location: providerAddressOf(state.metadata.authorizationEndpoint, fields),
      "Cache-Control": "no-store",
      "Set-Cookie": cookieTextOf(
        state,
        state.startCookie,
        sealed,
        `; Max-Age=${TO_SIGN_IN / MILLISECONDS_PER_SECOND}`,
      ),
    },
  };
};

/** Ends the session here and at the provider. Otherwise the next one at this browser would be the same person again. */
const leaveOf = (state: SignInState, request: Request): SignInAnswer => {
  state.sessions.take(cookieOf(request, state.sessionCookie));
  const end = state.metadata.endSessionEndpoint;
  const back = {
    client_id: state.provider.client,
    post_logout_redirect_uri: `${state.provider.address}${START_PAGE}`,
  };
  return {
    status: HttpStatus.noContent,
    headers: {
      Location: end === undefined ? START_PAGE : providerAddressOf(end, back),
      "Cache-Control": "no-store",
      "Set-Cookie": cookieTextOf(state, state.sessionCookie, "", "; Max-Age=0"),
    },
  };
};
