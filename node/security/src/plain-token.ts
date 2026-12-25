import { Charset } from "./charset.ts";
import { fail, JavaException } from "./java-exception.ts";
import type { NimbusObject } from "./nimbus-json.ts";

/** A part of a token as base64url writes it: no padding, no sign of the other alphabet, nothing else. */
const PLAIN_PART = /^[A-Za-z0-9_-]*$/;
const OBJECT_START = "{";
/**
 * Members of a header that no provider needs in a signed token, and that Nimbus and jose would each judge by rules
 * of their own: both builds refuse a token that names any of them, whatever its value.
 */
const SPECIAL_MEMBERS: readonly string[] = ["crit", "b64", "enc", "jwk", "x5c", "jku", "x5u"];

/**
 * Refuses a signed token that is not written plainly, before its keys are read, as Java's PlainTokens does: a part
 * in another spelling of base64, or a header that is no JSON object or names a special member. Nimbus would take
 * some of these and jose others; both builds refuse them all.
 */
export const refuseUnplainHeader = (parts: readonly string[], header: NimbusObject): void => {
  if (!parts.every((part) => PLAIN_PART.test(part))) {
    fail(JavaException.parse, "A part of the token is not written in base64url");
  }
  const headerText = Buffer.from(parts[0] ?? "", Charset.base64url).toString(Charset.utf8);
  if (
    !headerText.trimStart().startsWith(OBJECT_START) ||
    SPECIAL_MEMBERS.some((member) => header.has(member))
  ) {
    fail(JavaException.parse, "The header of the token is not plain");
  }
};

/** Refuses an audience that lists a null, which Nimbus would pass over and jose refuse. */
export const refuseNullAudience = (claims: NimbusObject): void => {
  const audience = claims.get("aud");
  if (Array.isArray(audience) && audience.includes(null)) {
    fail(JavaException.parse, "The audience of the token holds a null");
  }
};
