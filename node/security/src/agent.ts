import type { Person } from "@de-braighter/hexagon-flow";
import type { Request } from "@de-braighter/hexagon-rest";
import { claimsOfAccessToken } from "./access-tokens.ts";
import { SIGNATURES } from "./id-token.ts";
import { knownPersonOf } from "./known-person.ts";
import type { SignInState } from "./sign-in-state.ts";

/**
 * The person for whom a program brings an access token of the provider, as Java's OpenIdSignIn.agent knows it. The
 * token has to be made for the address that the request goes to, so it counts nowhere else. Every signature that
 * the provider alone can make counts, also one that its document does not offer, as in Java.
 */
export const agentOf = async (state: SignInState, request: Request): Promise<Person> => {
  const claims = await claimsOfAccessToken(
    request.headers.get("authorization"),
    `${state.provider.address}${request.path}`,
    { issuer: state.metadata.issuer, keys: state.keys, signatures: SIGNATURES, now: state.now },
  );
  return knownPersonOf(claims, state.provider.roles);
};
