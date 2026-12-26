import { type Declarations, declarationsOf } from "./declarations.ts";
import { type ApplicationFile, type ApplicationFiles, isFile } from "./files.ts";
import { raise } from "./raised.ts";
import type { CompileRules } from "./rules-port.ts";

/** A weave file read with the files it is made of. */
export interface ReadApplication {
  readonly file: string;
  /** The files that it lies among. */
  readonly files: ApplicationFiles;
  /** The names of the parts around it, such as lending.library, or empty for the outermost file. */
  readonly name: string;
  readonly declarations: Declarations;
  readonly parts: ReadonlyMap<string, ReadApplication>;
  /** Whether the file around it names only this file's contract, so that the part is still to be chosen. */
  readonly isOpen: boolean;
}

/** Reads a weave file and, through it, the files it is made of. A file whose parts cannot be read raises. */
export const applicationOf = (
  weaveFile: ApplicationFile,
  name: string,
  around: readonly string[],
  compileRules: CompileRules | undefined,
): ReadApplication => {
  const { files, path } = weaveFile;
  const file = files.paths.resolve(path);
  const declarations = declarationsOf(weaveFile, compileRules);
  const problems: string[] = [];
  const parts = new Map<string, ReadApplication>();
  const filesAround = [...around, file];
  for (const [partName, mount] of declarations.parts) {
    const target = files.paths.resolve(mount.weaveFile);
    if (filesAround.includes(target)) {
      problems.push(`parts.${partName}: the file would be a part of itself`);
    } else if (isFile({ files, path: target })) {
      const nested = name === "" ? partName : `${name}.${partName}`;
      const part = applicationOf({ files, path: target }, nested, filesAround, compileRules);
      if (mount.isOpen && !part.declarations.isContract) {
        problems.push(`parts.${partName}: contract names ${target}, which is no contract. Take it with use`);
      }
      parts.set(partName, { ...part, isOpen: mount.isOpen });
    } else {
      problems.push(`parts.${partName}: there is no weave file at ${target}`);
    }
  }
  raise(path, problems);
  return { file, files, name, declarations, parts, isOpen: false };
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
    const claimsInside = claimsOf(part, problems);
    const at = application.declarations.parts.get(name)?.at;
    for (const path of at === undefined ? [...claimsInside.keys()].sort() : [at]) {
      claim(path, `part ${name}`);
    }
  }
  return claims;
};
