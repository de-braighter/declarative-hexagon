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
  /** The person who sends the request, or undefined if nobody is signed in. */
  readonly personOf: (request: Request) => Person | undefined;
  /** A sign-in at a provider asks it on the way, so its answer may come later. */
  readonly answerOf: (request: Request) => SignInAnswer | Promise<SignInAnswer>;
}
