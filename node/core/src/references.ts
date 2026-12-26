import type { ApplicationFile } from "./files.ts";
import { isList, isObject, type Json, type JsonObject, memberOf, membersOf, valueAt } from "./json.ts";
import type { Paths } from "./paths.ts";
import { listOfElements, objectOfMembers } from "./written.ts";
import { Unreadable } from "./yaml-file.ts";

/** Reads one file of contracts. It throws Unreadable where it cannot. */
export type ReadFile = (file: ApplicationFile) => Json;

const EMPTY: JsonObject = {};

/**
 * Puts what a contract borrows from another file in its place, so that everything after this step reads one
 * document. A reference that cannot be followed becomes an empty object and a problem, as in the Java build.
 *
 * @param keepOwn whether references inside the file itself stay, because the reader follows them
 */
export const selfContainedOf = (
  { files, path }: ApplicationFile,
  value: Json,
  keepOwn: boolean,
  readFile: ReadFile,
  problems: string[],
): Json => {
  const home = files.paths.resolve(path);
  const documentsByPath = new Map<string, Json>();
  const cachedRead = (target: string): Json => {
    const known = documentsByPath.get(target) ?? readFile({ files, path: target });
    documentsByPath.set(target, known);
    return known;
  };
  return inline(
    { home, paths: files.paths, keepOwn, readFile: cachedRead, problems, around: [], document: value },
    home,
    value,
  );
};

/** What every step of one inlining shares. */
interface Inlining {
  readonly home: string;
  readonly keepOwn: boolean;
  readonly paths: Paths;
  readonly readFile: (path: string) => Json;
  readonly problems: string[];
  /** The places being followed, so that a circle is seen. */
  readonly around: string[];
  /** The document of the home file, where a reference that the reader follows itself must lead somewhere. */
  readonly document: Json;
}

const inline = (inlining: Inlining, file: string, value: Json): Json => {
  if (isList(value)) {
    return listOfElements(
      value.map((element) => inline(inlining, file, element)),
      value,
    );
  }
  if (!isObject(value)) {
    return value;
  }
  const reference = memberOf(value, "$ref");
  if (typeof reference !== "string" || isOwn(inlining, file, reference)) {
    if (typeof reference === "string") {
      checkOwn(inlining, file, reference);
    }
    const members = membersOf(value).map(([name, member]) => [name, inline(inlining, file, member)] as const);
    return objectOfMembers(members, value);
  }
  return follow(inlining, file, value, reference);
};

const isOwn = (inlining: Inlining, file: string, reference: string): boolean =>
  inlining.keepOwn && file === inlining.home && reference.startsWith("#");

/** A reference that the reader follows itself must lead somewhere, or the reader meets nothing there. */
const checkOwn = (inlining: Inlining, file: string, reference: string): void => {
  const where = `$ref ${reference} in ${inlining.paths.basename(file)}`;
  const fragment = reference.slice(1);
  if (fragment !== "" && !fragment.startsWith("/")) {
    inlining.problems.push(`${where}: what follows # must be empty or start with /`);
  } else if (valueAt(inlining.document, fragment) === undefined) {
    inlining.problems.push(`${where}: nothing is there`);
  }
};

const follow = (inlining: Inlining, file: string, value: JsonObject, reference: string): Json => {
  const where = `$ref ${reference} in ${inlining.paths.basename(file)}`;
  const [fileName, fragment] = splitAtHash(reference);
  const target = fileName === "" ? file : inlining.paths.resolve(inlining.paths.dirname(file), fileName);
  const place = `${target}#${fragment}`;
  reportBeside(inlining, where, value);
  if (inlining.around.includes(place)) {
    inlining.problems.push(`${where}: leads back to itself`);
    return EMPTY;
  }
  const found = foundOf(inlining, where, target, fragment);
  if (found === undefined) {
    return EMPTY;
  }
  inlining.around.push(place);
  const inlinedValue = inline(inlining, target, found);
  inlining.around.pop();
  return inlinedValue;
};

const reportBeside = (inlining: Inlining, where: string, value: JsonObject): void => {
  const beside = Object.keys(value)
    .filter((name) => name !== "$ref")
    .sort();
  if (beside.length > 0) {
    inlining.problems.push(
      `${where}: has [${beside.join(", ")}] beside it, which would change what the other file describes`,
    );
  }
};

/** What the reference names, or undefined and a problem. */
const foundOf = (inlining: Inlining, where: string, target: string, fragment: string): Json | undefined => {
  let document: Json;
  try {
    document = inlining.readFile(target);
  } catch (error) {
    if (error instanceof Unreadable) {
      inlining.problems.push(`${where}: the file cannot be read`);
      return undefined;
    }
    throw error;
  }
  if (fragment !== "" && !fragment.startsWith("/")) {
    inlining.problems.push(`${where}: what follows # must be empty or start with /`);
    return undefined;
  }
  const found = valueAt(document, fragment);
  if (found === undefined) {
    inlining.problems.push(`${where}: nothing is there`);
  }
  return found;
};

/** The file and the fragment of a reference, split at the first #. */
const splitAtHash = (reference: string): readonly [string, string] => {
  const hash = reference.indexOf("#");
  return hash < 0 ? [reference, ""] : [reference.slice(0, hash), reference.slice(hash + 1)];
};
