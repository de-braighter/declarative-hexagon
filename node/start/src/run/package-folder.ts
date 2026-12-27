import { existsSync, readFileSync, realpathSync, statSync } from "node:fs";
import { dirname, join, sep } from "node:path";
import { applicationOf, type ReadApplication } from "@de-braighter/hexagon-core";
import { diskFileOf } from "@de-braighter/hexagon-files";
import { compileRules } from "@de-braighter/hexagon-rules";
import { pageOfFolder } from "@de-braighter/hexagon-ui";
import { type Manifest, manifestOfText } from "./package-manifest.ts";

/** A package found in its folder: what it says of itself, and its files as the start takes them. */
export interface Package {
  readonly folder: string;
  readonly manifest: Manifest;
  readonly weave: string;
  /** The modules of the hooks: a file for the outermost weave file, or part=file. */
  readonly code: readonly string[];
  /** The folder of another page, where the package brings one. */
  readonly page?: string;
}

/** The names of the files and folders of a package that have a place of their own. */
const Place = { manifest: "package.yaml", weave: "weave.yaml", page: "page" } as const;

/** The files that may hold the hooks of the weave file beside them. */
const HOOK_FILES = ["hooks.ts", "hooks.js"] as const;

/** A package that no environment can run, with every reason. */
export class WrongPackage extends Error {
  override readonly name = "WrongPackage";

  constructor(file: string, problems: readonly string[]) {
    super(`${file}:\n${problems.map((problem) => `- ${problem}`).join("\n")}`);
  }
}

/**
 * The package of a folder. Everything in it is found by its place, so nobody has to name it.
 * @param ownVersion the version of this build, which the package must fit
 */
export const packageOf = (folder: string, ownVersion: string): Package => {
  if (!isFolder(folder)) {
    throw new WrongPackage(folder, ["there is no such folder"]);
  }
  const manifest = manifestOfFile(join(folder, Place.manifest), ownVersion);
  const weave = join(folder, Place.weave);
  if (!existsSync(weave)) {
    throw new WrongPackage(folder, [`${Place.weave} is missing`]);
  }
  const application = applicationOf(diskFileOf(weave), "", [], compileRules);
  raiseOf(folder, outsideProblemsOf(application, realpathSync(folder)));
  const page = pageOf(folder);
  const code = hookModulesOf(application);
  return { folder, manifest, weave, code, ...(page === undefined ? {} : { page }) };
};

/** The folder of the page of the package, if there is one. Its files are judged as those of any other page. */
const pageOf = (folder: string): string | undefined => {
  const page = join(folder, Place.page);
  if (!existsSync(page)) {
    return undefined;
  }
  const judged = pageOfFolder(diskFileOf(page));
  if ("problem" in judged) {
    throw new WrongPackage(folder, [judged.problem]);
  }
  return page;
};

const isFolder = (path: string): boolean => existsSync(path) && statSync(path).isDirectory();

const raiseOf = (file: string, problems: readonly string[]): void => {
  if (problems.length > 0) {
    throw new WrongPackage(file, problems);
  }
};

const manifestOfFile = (file: string, ownVersion: string): Manifest => {
  if (!existsSync(file)) {
    throw new WrongPackage(dirname(file), [`${Place.manifest} is missing`]);
  }
  const read = manifestOfText(readFileSync(file, "utf8"), ownVersion);
  if ("problems" in read) {
    throw new WrongPackage(file, read.problems);
  }
  return read.manifest;
};

/** A package holds everything it needs, so a weave file outside of it, also behind a link, is refused. */
const outsideProblemsOf = (application: ReadApplication, folder: string): readonly string[] => [
  ...(realpathSync(application.file).startsWith(folder + sep)
    ? []
    : [`part ${application.name} lies outside of the package`]),
  ...[...application.parts.values()].flatMap((part) => outsideProblemsOf(part, folder)),
];

/** The modules of the hooks of the file and of its parts, each found beside its weave file. */
const hookModulesOf = (application: ReadApplication): readonly string[] => {
  const folder = dirname(application.file);
  const files = HOOK_FILES.map((name) => join(folder, name)).filter((file) => existsSync(file));
  if (files.length > 1) {
    throw new WrongPackage(folder, [`${HOOK_FILES.join(" and ")} are both there, and only one can count`]);
  }
  const own = files.map((file) => (application.name === "" ? file : `${application.name}=${file}`));
  return [...own, ...[...application.parts.values()].flatMap(hookModulesOf)];
};
