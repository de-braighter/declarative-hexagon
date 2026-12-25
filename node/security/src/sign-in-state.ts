import type { Person } from "@de-braighter/hexagon-flow";
import type { JWTVerifyGetKey } from "jose";
import type { Kept } from "./kept.ts";
import type { Metadata } from "./metadata.ts";
import type { Provider } from "./provider.ts";
import type { Sealed } from "./sealed.ts";
import type { Authentication } from "./token-exchange.ts";

/** What a sign-in at a provider knows from its start on, and what it keeps meanwhile. */
export interface SignInState {
  readonly provider: Provider;
  readonly metadata: Metadata;
  /** The signatures of ID tokens that both this application and the provider accept. */
  readonly signatures: readonly string[];
  readonly keys: JWTVerifyGetKey;
  readonly authentication: Authentication;
  /** What a browser keeps, sealed, between the start and the way back. */
  readonly started: Sealed;
  /** The states of the persons who have come back. The browser could send the same answer again. */
  readonly used: Kept<boolean>;
  readonly sessions: Kept<Person>;
  readonly callback: string;
  readonly startCookie: string;
  readonly sessionCookie: string;
}
