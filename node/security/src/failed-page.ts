import { HttpStatus } from "@de-braighter/hexagon-flow";
import type { SignInAnswer } from "@de-braighter/hexagon-rest";

const IN = "/sign-in";

/** Why a sign-in failed, as the person reads it, with the status that says so; as Java's OpenIdSignIn words it. */
export const Failure = {
  unknownStart: {
    status: HttpStatus.badRequest,
    text: "This sign-in has taken too long, or it was started elsewhere.",
  },
  wrongState: { status: HttpStatus.badRequest, text: "This sign-in was started elsewhere." },
  wrongIssuer: { status: HttpStatus.badRequest, text: "This answer comes from another provider." },
  refused: { status: HttpStatus.forbidden, text: "The provider has not signed you in." },
  unreadable: { status: HttpStatus.badRequest, text: "The answer of the provider cannot be read." },
  used: { status: HttpStatus.badRequest, text: "This sign-in has been used already." },
  unconfirmed: { status: HttpStatus.badGateway, text: "The provider could not confirm who you are." },
} as const;
export type Failure = (typeof Failure)[keyof typeof Failure];

/** @param reason for the operator. It names no token, no code and no person */
export const failedAnswerOf = (failure: Failure, reason: string): SignInAnswer => {
  process.stderr.write(`A sign-in has failed: ${reason}\n`);
  return {
    status: failure.status,
    headers: {
      "Cache-Control": "no-store",
      "Content-Security-Policy":
        "default-src 'none'; base-uri 'none'; form-action 'none'; frame-ancestors 'none'",
    },
    html: `<!doctype html>
<html lang="en">
<meta charset="utf-8">
<meta name="viewport" content="width=device-width">
<title>Not signed in</title>
<h1>You are not signed in</h1>
<p>${failure.text}</p>
<p><a href="${IN}">Try again</a></p>
</html>
`,
  };
};
