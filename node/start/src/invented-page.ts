import { HttpStatus } from "@de-braighter/hexagon-flow";
import { formEncodedOf, type SignInAnswer, SignInPath } from "@de-braighter/hexagon-rest";
import type { RolesByName } from "./persons-file.ts";

/** Half of a pair of UTF-16 that stands alone, which Java writes as a question mark when it encodes UTF-8. */
const LONE_SURROGATE = /[\uD800-\uDBFF](?![\uDC00-\uDFFF])|(?<![\uD800-\uDBFF])[\uDC00-\uDFFF]/g;

/** A text inside HTML, as Java's InventedPersons writes it. */
const htmlTextOf = (raw: string): string =>
  raw.replaceAll("&", "&amp;").replaceAll("<", "&lt;").replaceAll('"', "&quot;");

const buttonOf = (back: string, [name, roles]: readonly [string, ReadonlySet<string>]): string =>
  `<form method="post" action="${SignInPath.in}?person=${formEncodedOf(name)}&amp;back=${formEncodedOf(back)}">` +
  `<button>${htmlTextOf(name)}</button> ${htmlTextOf([...roles].join(", "))}</form>\n`;

/** The page where somebody chooses who to be, the same as Java's. */
export const choicePageOf = (rolesByName: RolesByName, back: string): SignInAnswer => ({
  status: HttpStatus.ok,
  headers: {
    "Cache-Control": "no-store",
    "Content-Security-Policy":
      "default-src 'none'; form-action 'self'; base-uri 'none'; frame-ancestors 'none'",
  },
  html: `<!doctype html>
<html lang="en">
<meta charset="utf-8">
<meta name="viewport" content="width=device-width">
<title>Sign in</title>
<h1>Who are you?</h1>
<p>These persons are invented, to try the application. There is no password.</p>
${[...rolesByName].map((person) => buttonOf(back, person)).join("")}</html>
`.replace(LONE_SURROGATE, "?"),
});
