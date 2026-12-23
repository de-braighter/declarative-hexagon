import { statSync } from "node:fs";
import { resolve } from "node:path";
import { type Declarations, declarationsOf } from "./declarations.ts";
import { raise } from "./raised.ts";
import type { CompileRules } from "./rules-port.ts";

/** A weave file read with the files it is made of. */
export interface ReadApplication {
  readonly file: string;
  /** The names of the parts around it, such as lending.library, or empty for the outermost file. */
  readonly name: string;
  readonly declarations: Declarations;
  readonly parts: ReadonlyMap<string, ReadApplication>;
}

const isFile = (path: string): boolean => statSync(path, { throwIfNoEntry: false })?.isFile() ?? false;

/** Reads a weave file and, through it, the files it is made of. A file whose parts cannot be read raises. */
export const applicationOf = (
  weaveFile: string,
  name: string,
  around: readonly string[],
  compileRules: CompileRules | undefined,
): ReadApplication => {
  const file = resolve(weaveFile);
  const declarations = declarationsOf(weaveFile, compileRules);
  const problems: string[] = [];
  const parts = new Map<string, ReadApplication>();
  const inside = [...around, file];
  for (const [partName, mount] of declarations.parts) {
    const target = resolve(mount.weaveFile);
    if (inside.includes(target)) {
      problems.push(`parts.${partName}: the file would be a part of itself`);
    } else if (isFile(target)) {
      const nested = name === "" ? partName : `${name}.${partName}`;
      parts.set(partName, applicationOf(target, nested, inside, compileRules));
    } else {
      problems.push(`parts.${partName}: there is no weave file at ${target}`);
    }
  }
  raise(weaveFile, problems);
  return { file, name, declarations, parts };
};

/**
 * The paths a file claims: its resources, the places of its parts, and what a part without a place claims. A
 * request must have one answer, so nothing claimed by one may be the same as, or lie below, what another claims.
 */
export const claimsOf = (application: ReadApplication, problems: string[]): ReadonlyMap<string, string> => {
  const where = application.name === "" ? "" : `in part ${application.name}: `;
  const claims = new Map<string, string>();
  const claim = (path: string, who: string): void => {
    for (const [other, owner] of [...claims].sort(([first], [second]) => (first < second ? -1 : 1))) {
      if (owner === who) {
        continue;
      }
      if (other === path) {
        problems.push(
          `${where}${path}: ${owner} and ${who} both offer it, so give one of them a place of its own with at`,
        );
      } else if (other.startsWith(`${path}/`) || path.startsWith(`${other}/`)) {
        problems.push(`${where}${path} of ${who} and ${other} of ${owner} would answer the same requests`);
      }
    }
    if (!claims.has(path)) {
      claims.set(path, who);
    }
  };
  for (const resource of application.declarations.resources.values()) {
    if (resource.http) {
      claim(resource.path, "the file itself");
    }
  }
  for (const [name, part] of application.parts) {
    const inside = claimsOf(part, problems);
    const at = application.declarations.parts.get(name)?.at;
    for (const path of at === undefined ? [...inside.keys()].sort() : [at]) {
      claim(path, `part ${name}`);
    }
  }
  return claims;
};
