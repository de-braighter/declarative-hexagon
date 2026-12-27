import { existsSync } from "node:fs";
import { resolve } from "node:path";
import { pathToFileURL } from "node:url";
import { type Hook, NO_HOOKS_BY_NAME, type Store } from "@de-braighter/hexagon-flow";

/**
 * The handwritten code of an application that the start loads: the hooks of the outermost file by the names its
 * weave file uses, and those of each part by the part's name, such as lending.library, since each part keeps its
 * own code, as Java gives each part a registry of its own.
 */
export interface Code {
  readonly hooksByName: ReadonlyMap<string, Hook>;
  readonly hooksByPart: ReadonlyMap<string, ReadonlyMap<string, Hook>>;
  /** The stores that a program gives in place of those of the start, by part and path, with "" for the outermost file. */
  readonly storesByPart?: ReadonlyMap<string, ReadonlyMap<string, Store>>;
}

/** The code of an application without handwritten code. */
export const NO_CODE: Code = { hooksByName: NO_HOOKS_BY_NAME, hooksByPart: new Map() };

/** How a command line names the module of a part: part=module, such as lending.library=library.ts. */
const PART_AND_MODULE = /^([A-Za-z0-9_-]+(?:\.[A-Za-z0-9_-]+)*)=(.+)$/;

/** One module of code as the command line names it: the part it belongs to, empty for the outermost file. */
export interface Module {
  readonly part: string;
  readonly file: string;
}

/**
 * The module that an entry of the command line names. An entry that is a file is the outermost file's module,
 * also where its name holds a =, so that no file is taken for a part.
 */
export const moduleOf = (entry: string): Module => {
  const partAndModule = existsSync(entry) ? null : PART_AND_MODULE.exec(entry);
  return partAndModule?.[1] === undefined || partAndModule[2] === undefined
    ? { part: "", file: entry }
    : { part: partAndModule[1], file: partAndModule[2] };
};

/** The hooks of the part of this name, or of the outermost file for the empty name. */
export const hooksOfPart = (code: Code, part: string): ReadonlyMap<string, Hook> =>
  part === "" ? code.hooksByName : (code.hooksByPart.get(part) ?? NO_HOOKS_BY_NAME);

/**
 * The code that the modules export, as Java's registry gives names to code: an object `hooks` whose members are
 * the hooks by name. A module that exports anything else under that name is refused, so no hook goes missing.
 * @param modules each a file for the outermost weave file, or part=file for a part
 */
export const codeOf = async (modules: readonly string[]): Promise<Code> => {
  let hooksByName = NO_HOOKS_BY_NAME;
  const hooksByPart = new Map<string, ReadonlyMap<string, Hook>>();
  for (const { part, file } of modules.map(moduleOf)) {
    const hooks = await hooksOfModule(file);
    if (part === "") {
      hooksByName = hooks;
    } else {
      hooksByPart.set(part, hooks);
    }
  }
  return { hooksByName, hooksByPart };
};

const hooksOfModule = async (file: string): Promise<ReadonlyMap<string, Hook>> => {
  const module: unknown = await import(pathToFileURL(resolve(file)).href);
  const hooks: unknown =
    typeof module === "object" && module !== null ? Reflect.get(module, "hooks") : undefined;
  if (typeof hooks !== "object" || hooks === null) {
    throw new Error(`${file}: the export hooks must be an object of functions by name`);
  }
  return new Map(Object.entries(hooks).map(([name, hook]) => [name, hookOf(file, name, hook)]));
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
