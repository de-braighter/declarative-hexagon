import type { Person } from "@de-braighter/hexagon-flow";
import type { Request } from "./request.ts";

/** The paths of a sign-in that a page sends somebody to, as Java's SignIn names them. */
export const SignInPath = { in: "/sign-in", out: "/sign-out" } as const;
export type SignInPath = (typeof SignInPath)[keyof typeof SignInPath];

/** What a sign-in answers at one of its own paths: a status, headers such as a cookie, and a page of HTML. */
export interface SignInAnswer {
  readonly status: number;
  readonly headers: Readonly<Record<string, string>>;
  readonly html?: string;
}

/**
 * Knows who sends a request, as Java's SignIn does. The contract says which role an operation needs; who has it,
 * and how a person proves to be that person, is decided here. A refusal is thrown as a Problem.
 */
export interface SignIn {
  /** Where people reach this application, such as https://expenses.example, where the sign-in knows it. */
  readonly address?: string;
  /** The paths that the sign-in answers itself. */
  readonly paths: ReadonlySet<string>;
  /** The provider that gives a program the token of a person, as it calls itself, where there is one. */
  readonly issuer?: string;
  /**
   * The person who sends the request, or undefined if nobody is signed in. A program that brings a token acts for the
   * person of the token, or as itself; a wrong token is thrown as a Problem of 401.
   */
  readonly personOf: (request: Request) => Person | undefined | Promise<Person | undefined>;
  /**
   * The person in whose name a program sends the request, by the header Authorization alone and never a cookie, or
   * undefined. What stands there and is wrong is thrown as a Problem of 401, as is nothing where there is an issuer.
   */
  readonly agentOf?: (request: Request) => Person | undefined | Promise<Person | undefined>;
  /** A sign-in at a provider asks it on the way, so its answer may come later. */
  readonly answerOf: (request: Request) => SignInAnswer | Promise<SignInAnswer>;
}
