import { resolve } from "node:path";
import { pathToFileURL } from "node:url";
import type { Hook } from "@de-braighter/hexagon-flow";

/** The handwritten code of an application that the start loads: its hooks by the names the weave file uses. */
export interface Code {
  readonly hooksByName: ReadonlyMap<string, Hook>;
}

/** The code of an application without handwritten code. */
export const NO_CODE: Code = { hooksByName: new Map() };

/**
 * The code that a module exports, as Java's registry gives names to code: an object `hooks` whose members are
 * the hooks by name. A module that exports anything else under that name is refused, so no hook goes missing.
 */
export const codeOf = async (file: string | undefined): Promise<Code> => {
  if (file === undefined) {
    return NO_CODE;
  }
  const module: unknown = await import(pathToFileURL(resolve(file)).href);
  const hooks: unknown =
    typeof module === "object" && module !== null ? Reflect.get(module, "hooks") : undefined;
  if (typeof hooks !== "object" || hooks === null) {
    throw new Error(`${file}: the export hooks must be an object of functions by name`);
  }
  return {
    hooksByName: new Map(Object.entries(hooks).map(([name, hook]) => [name, hookOf(file, name, hook)])),
  };
};

const hookOf = (file: string, name: string, hook: unknown): Hook => {
  if (typeof hook !== "function") {
    throw new Error(`${file}: the hook ${name} must be a function`);
  }
  // Nothing can check what a function of JavaScript takes or answers, so the hook is called and awaited as Hook says.
  return async (call, tools) => {
    await Reflect.apply(hook, undefined, [call, tools]);
  };
};
