import { isEncrypted } from "./provider.ts";
import type { SignInState } from "./sign-in-state.ts";

/** Lax, because the way back from the provider is a link from another site. */
export const cookieTextOf = (state: SignInState, name: string, value: string, more: string): string =>
  `${name}=${value}; Path=/; HttpOnly; SameSite=Lax${isEncrypted(state.provider) ? "; Secure" : ""}${more}`;
