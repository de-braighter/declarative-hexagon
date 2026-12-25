import type { Person } from "@de-braighter/hexagon-flow";
import { HttpStatus } from "@de-braighter/hexagon-flow";
import { cookieOf, type Request, type SignInAnswer } from "@de-braighter/hexagon-rest";
import { cookieTextOf } from "./cookie-text.ts";
import { Failure, failedAnswerOf } from "./failed-page.ts";
import { claimsOfIdToken } from "./id-token.ts";
import { javaNameOf } from "./java-exception.ts";
import { knownPersonOf } from "./known-person.ts";
import type { SignInState } from "./sign-in-state.ts";
import { idTokenOf } from "./token-exchange.ts";
import { UnreadableWayBack, type WayBack, wayBackOf } from "./way-back.ts";

/** What has to be known again when the person comes back from the provider. The browser keeps it, sealed. */
export interface Started {
  readonly state: string;
  readonly nonce: string;
  readonly verifier: string;
  readonly back: string;
}

const STARTED_PARTS = 4;

const startedOf = (text: string | undefined): Started | undefined => {
  const parts = text?.split("\n");
  if (parts === undefined || parts.length < STARTED_PARTS) {
    return undefined;
  }
  const [state = "", nonce = "", verifier = "", back = ""] = parts;
  return { state, nonce, verifier, back };
};

/** The person comes back with a code. It is worth something only together with what was remembered here. */
export const finishOf = async (state: SignInState, request: Request): Promise<SignInAnswer> => {
  const mine = startedOf(state.started.open(cookieOf(request, state.startCookie)));
  if (mine === undefined) {
    return failedAnswerOf(Failure.unknownStart, "unknown start");
  }
  const codeOrAnswer = codeOf(state, mine, request);
  if (typeof codeOrAnswer !== "string") {
    return codeOrAnswer;
  }
  if (!state.used.keepAs(mine.state, true)) {
    return failedAnswerOf(Failure.used, "used state");
  }
  const personOrReason = await personOf(state, codeOrAnswer, mine);
  if (typeof personOrReason === "string") {
    return failedAnswerOf(Failure.unconfirmed, personOrReason);
  }
  // A new session, so that nobody can have prepared the one that is used from here on.
  state.sessions.take(cookieOf(request, state.sessionCookie));
  return {
    status: HttpStatus.seeOther,
    headers: {
      Location: mine.back,
      "Cache-Control": "no-store",
      "Set-Cookie": cookieTextOf(state, state.sessionCookie, state.sessions.keep(personOrReason), ""),
    },
  };
};

/** The code that the provider gave, or the answer to a way back that is not this sign-in's. */
const codeOf = (state: SignInState, mine: Started, request: Request): string | SignInAnswer => {
  let wayBack: WayBack;
  try {
    wayBack = wayBackOf(state.callback, request.query);
  } catch (error) {
    if (error instanceof UnreadableWayBack) {
      return failedAnswerOf(Failure.unreadable, error.javaName);
    }
    throw error;
  }
  if (wayBack.state !== mine.state) {
    return failedAnswerOf(Failure.wrongState, "wrong state");
  }
  const isOtherIssuer =
    wayBack.issuer === undefined
      ? state.metadata.namesItselfInTheAnswer
      : wayBack.issuer !== state.metadata.issuer.trim();
  if (isOtherIssuer) {
    return failedAnswerOf(Failure.wrongIssuer, "wrong issuer");
  }
  if (wayBack.error !== undefined) {
    return failedAnswerOf(Failure.refused, `the provider answered ${wayBack.error}`);
  }
  return wayBack.code ?? failedAnswerOf(Failure.unreadable, "no code");
};

/** Changes the code for an ID token and checks it; the reason where the provider does not confirm the person. */
const personOf = async (state: SignInState, code: string, mine: Started): Promise<Person | string> => {
  try {
    const token = await idTokenOf({
      endpoint: state.metadata.tokenEndpoint,
      authentication: state.authentication,
      client: state.provider.client,
      secret: state.provider.secret,
      code,
      callback: state.callback,
      verifier: mine.verifier,
    });
    if (token === undefined) {
      return "no token";
    }
    const claims = await claimsOfIdToken(token, {
      issuer: state.metadata.issuer,
      client: state.provider.client,
      signatures: state.signatures,
      keys: state.keys,
      nonce: mine.nonce,
      now: state.now,
    });
    return knownPersonOf(claims, state.provider.roles);
  } catch (error) {
    return javaNameOf(error);
  }
};
