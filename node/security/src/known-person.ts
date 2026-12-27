import type { Person } from "@de-braighter/hexagon-flow";
import { isJavaBlank, javaTextOf } from "./java-text.ts";
import type { NimbusJson, NimbusObject } from "./nimbus-json.ts";
import type { Programs } from "./programs.ts";

const NAME_CLAIMS: readonly string[] = ["name", "preferred_username"];

/** The person as the provider described it at the sign-in, as Java's OpenIdSignIn knows it. */
export const knownPersonOf = (claims: NimbusObject, rolesClaim: string): Person => {
  const roles = rolesOf(claims, rolesClaim);
  return { id: javaTextOf(claims.get("sub")), name: nameOf(claims), has: (role: string) => roles.has(role) };
};

/** A program has the roles that whoever runs the application gave it, whatever its token says. */
export const knownProgramOf = (name: string, programs: Programs): Person => ({
  id: `program:${name}`,
  name,
  has: (role: string) => programs.get(name)?.has(role) ?? false,
});

const isName = (value: NimbusJson | undefined): value is string =>
  typeof value === "string" && !isJavaBlank(value);

const nameOf = (claims: NimbusObject): string => {
  const claim = NAME_CLAIMS.find((name) => isName(claims.get(name)));
  return javaTextOf(claims.get(claim ?? "sub"));
};

/** Goes down the path to the claim. Whoever has no roles there has none. */
const rolesOf = (claims: NimbusObject, rolesClaim: string): ReadonlySet<string> => {
  let found: NimbusJson | undefined = claims.get(rolesClaim);
  if (found === undefined || found === null) {
    found = claims;
    for (const step of javaSplitOf(rolesClaim)) {
      found = found instanceof Map ? found.get(step) : undefined;
    }
  }
  if (typeof found === "string") {
    return new Set([found]);
  }
  return new Set(Array.isArray(found) ? found.map(javaTextOf) : []);
};

/** Java's String.split by a dot: the parts between the dots, without the empty ones at the end. */
const javaSplitOf = (path: string): readonly string[] => {
  const steps = path.split(".");
  while (steps.length > 1 && steps.at(-1) === "") {
    steps.pop();
  }
  return steps.length === 1 && steps[0] === "" && path !== "" ? [] : steps;
};
