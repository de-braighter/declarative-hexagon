import type { Person } from "@de-braighter/hexagon-flow";
import type { JWTPayload } from "jose";

const NAME_CLAIMS: readonly string[] = ["name", "preferred_username"];

/** The person as the provider described it at the sign-in, as Java's OpenIdSignIn knows it. */
export const knownPersonOf = (claims: JWTPayload, rolesClaim: string): Person => {
  const roles = rolesOf(claims, rolesClaim);
  return { id: javaTextOf(claims.sub), name: nameOf(claims), has: (role: string) => roles.has(role) };
};

const javaTextOf = (value: unknown): string => (value === undefined ? "null" : String(value));

const nameOf = (claims: JWTPayload): string => {
  for (const claim of NAME_CLAIMS) {
    const name = claims[claim];
    if (typeof name === "string" && name.trim() !== "") {
      return name;
    }
  }
  return javaTextOf(claims.sub);
};

/** Goes down the path to the claim. Whoever has no roles there has none. */
const rolesOf = (claims: JWTPayload, rolesClaim: string): ReadonlySet<string> => {
  let found: unknown = claims[rolesClaim];
  if (found === undefined || found === null) {
    found = claims;
    for (const step of javaSplitOf(rolesClaim)) {
      found = isObject(found) ? Reflect.get(found, step) : undefined;
    }
  }
  if (typeof found === "string") {
    return new Set([found]);
  }
  return new Set(Array.isArray(found) ? found.map((role: unknown) => javaTextOf(role)) : []);
};

/** Java's String.split: the parts between the dots, without the empty ones at the end. */
const javaSplitOf = (path: string): readonly string[] => {
  const steps = path.split(".");
  while (steps.length > 1 && steps.at(-1) === "") {
    steps.pop();
  }
  return steps.length === 1 && steps[0] === "" && path !== "" ? [] : steps;
};

const isObject = (value: unknown): value is object =>
  typeof value === "object" && value !== null && !Array.isArray(value);
