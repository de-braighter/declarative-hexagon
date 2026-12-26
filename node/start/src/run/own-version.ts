import { readFileSync } from "node:fs";

/** The version of this build, as its package.json names it. */
export const ownVersionOf = (): string => {
  const content: unknown = JSON.parse(readFileSync(new URL("../../package.json", import.meta.url), "utf8"));
  const version: unknown =
    typeof content === "object" && content !== null ? Reflect.get(content, "version") : undefined;
  if (typeof version !== "string") {
    throw new Error("The package.json of the start names no version");
  }
  return version;
};
