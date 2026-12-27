import type { Person } from "@de-braighter/hexagon-flow";
import type { Request } from "@de-braighter/hexagon-rest";
import { programOf } from "./access-claims.ts";
import { claimsOfAccessToken } from "./access-tokens.ts";
import { SIGNATURES } from "./id-token.ts";
import { knownPersonOf, knownProgramOf } from "./known-person.ts";
import type { SignInState } from "./sign-in-state.ts";

/**
 * Who acts at the door of agents, as Java's OpenIdSignIn.agent knows it. The token has to be made for the address
 * that the request goes to, so it counts nowhere else.
 */
export const agentOf = (state: SignInState, request: Request): Promise<Person> =>
  personOfToken(state, request, `${state.provider.address}${request.path}`);

/**
 * Who acts by an access token outside the door of agents, as Java's OpenIdSignIn.person knows it. The token has to be
 * made for the address of the application.
 */
export const bearerOf = (state: SignInState, request: Request): Promise<Person> =>
  personOfToken(state, request, state.provider.address);

/**
 * Who acts by the access token of the provider that a program brings: the person whom it was made for, or the program
 * itself where it is admitted. Every signature that the provider alone can make counts, also one that its document
 * does not offer, as in Java.
 */
const personOfToken = async (state: SignInState, request: Request, audience: string): Promise<Person> => {
  const claims = await claimsOfAccessToken(request.headers.get("authorization"), {
    issuer: state.metadata.issuer,
    keys: state.keys,
    signatures: SIGNATURES,
    now: state.now,
    audience,
    isAdmitted: (program) => state.provider.programs.has(program),
  });
  const program = programOf(claims);
  return program === undefined
    ? knownPersonOf(claims, state.provider.roles)
    : knownProgramOf(program, state.provider.programs);
};
