import { DefaultPart, OpenPlace, type ReadApplication, type Resource } from "@de-braighter/hexagon-core";
import { migrationStoreProblemsOf, storageProblemsOf } from "@de-braighter/hexagon-sql";
import type { Drawn, PageFiles } from "@de-braighter/hexagon-ui";
import { type Code, hooksOfPart } from "./code.ts";
import { hookRefusalsOf } from "./hook-problems.ts";
import { pagesOf, partPageProblemsOf } from "./page-problems.ts";
import { fitProblemsOf } from "./sign-in-problems.ts";
import { formatRefusalsOf, startProblemsOf } from "./start-problems.ts";

/**
 * Raises the problems of every file of the application and of the place where it runs, and refuses what this build
 * cannot serve yet. Every file is checked before the first one is built, so a mistake in one leaves no other half
 * started, as in the Java build.
 * @param signInPaths the paths of the application's sign-in, or undefined where it has none
 * @param doorPaths the paths of the other doors of the application, such as the one for agents
 */
export const checkApplication = (
  application: ReadApplication,
  code: Code,
  signInPaths: ReadonlySet<string> | undefined,
  drawn: Drawn,
  doorPaths: readonly string[] = [],
): PageFiles["files"] => {
  const files = checkedPagesOf(application, code, drawn);
  checkFits(application, signInPaths, [...files.keys()], doorPaths);
  checkServed(application, code);
  return files;
};

/**
 * The problems of the files alone, whoever will run them: whether somebody can sign in, and at which paths, belongs
 * to the place where the application runs, so nothing is said of it, as in Java's check.
 */
export const checkFiles = (application: ReadApplication, code: Code, drawn: Drawn): void => {
  checkedPagesOf(application, code, drawn);
  checkServed(application, code);
};

/**
 * Raises the problems of every file of the application, each with its own file.
 * @returns the files of the pages of the whole application
 */
const checkedPagesOf = (application: ReadApplication, code: Code, drawn: Drawn): PageFiles["files"] => {
  raise(application.file, choiceProblemsOf(application));
  checkRunnable(application);
  return checkFile(application, code, drawn);
};

/** Refuses what this build cannot serve yet, so nobody takes it for the whole, and code of a part that is not there. */
const checkServed = (application: ReadApplication, code: Code): void => {
  const refusals = refusalsOfTree(application);
  if (refusals.length > 0) {
    throw new Error(
      `${application.file}: the Node.js build cannot serve this yet:\n${refusals.map((one) => `- ${one}`).join("\n")}`,
    );
  }
  // The Java build is given its code by a function of the part's name, so it has no such problem to come first.
  checkCodeOfParts(application, code);
};

/** Raises the problems, if there are any, as the problems of the file. */
export const raise = (file: string, problems: readonly string[]): void => {
  if (problems.length > 0) {
    throw new Error(`${file}:\n${problems.map((one) => `- ${one}`).join("\n")}`);
  }
};

const checkCodeOfParts = (application: ReadApplication, code: Code): void => {
  const names = new Set(partNamesOf(application));
  const namesWithoutPart = [...code.hooksByPart.keys()].filter((name) => !names.has(name));
  raise(
    application.file,
    namesWithoutPart.map((name) => `the code names the part ${name}, which the application does not have`),
  );
};

/**
 * What set chooses for an open place needs a catalogue of applications, which this start does not have, as the
 * start of the Java build does not.
 */
const choiceProblemsOf = (application: ReadApplication): readonly string[] => {
  const where = application.name === "" ? "" : `in part ${application.name}: `;
  const choosesAnApplication = [...application.declarations.set.keys()].some(isPlaceOfAContract);
  return [
    ...(choosesAnApplication
      ? [
          `${where}set needs a catalogue to choose from, so start with application(weaveFile, catalogue, registries)`,
        ]
      : []),
    ...[...application.parts.values()].flatMap(choiceProblemsOf),
  ];
};

const CONTRACT_PLACES: ReadonlySet<string> = new Set(Object.values(OpenPlace));

const isPlaceOfAContract = (place: string): boolean =>
  CONTRACT_PLACES.has(place.slice(place.lastIndexOf(".") + 1));

/** Raises for the first file that nobody can run: a part still to be chosen, or a contract without an inside. */
const checkRunnable = (application: ReadApplication): void => {
  if (application.isOpen) {
    raise(application.file, [
      `part '${application.name}' is still open: it asks for an application that keeps this contract. Choose one with set`,
    ]);
  }
  if (application.declarations.isContract) {
    const who = application.name === "" ? "this" : `part '${application.name}'`;
    raise(application.file, [
      `${who} is a contract: it says what holds and has no inside, so it cannot run. Run an application that implements it`,
    ]);
  }
  for (const part of application.parts.values()) {
    checkRunnable(part);
  }
};

const partNamesOf = (application: ReadApplication): readonly string[] =>
  [...application.parts.values()].flatMap((part) => [part.name, ...partNamesOf(part)]);

/**
 * Raises the problems of each file in Java's order: what the file says and its hooks, else the types of the columns,
 * each with a part's ui.yaml that only the whole application can draw, then the pages of the whole application,
 * which are drawn only once the rest is right.
 * @returns the files of the pages of the whole application, none for a part
 */
const checkFile = (application: ReadApplication, code: Code, drawn: Drawn): PageFiles["files"] => {
  const resources = [...application.declarations.resources.values()];
  const checkProblems = [
    ...application.declarations.problems,
    ...startProblemsOf(resources, hooksOfPart(code, application.name)),
  ];
  const { migrations } = application.declarations;
  const noStore = migrationStoreProblemsOf(resources, migrations);
  const problems =
    checkProblems.length > 0 || noStore.length > 0
      ? [...checkProblems, ...noStore]
      : storageProblemsOf(resources, migrations);
  raise(application.file, [...problems, ...partPageProblemsOf(application)]);
  const pages = application.name === "" ? pagesOf(application, drawn) : { files: new Map(), problems: [] };
  raise(application.file, pages.problems);
  for (const part of application.parts.values()) {
    checkFile(part, code, drawn);
  }
  return pages.files;
};

/** What only the place where the application runs can get wrong: the sign-in and the paths of its pages. */
const checkFits = (
  application: ReadApplication,
  signInPaths: ReadonlySet<string> | undefined,
  pagePaths: readonly string[],
  doorPaths: readonly string[],
): void => {
  raise(application.file, fitProblemsOf(application, signInPaths, pagePaths, doorPaths));
  for (const part of application.parts.values()) {
    checkFits(part, undefined, [], []);
  }
};

const refusalsOfTree = (application: ReadApplication): readonly string[] => [
  ...refusalsOf(application),
  ...[...application.parts.values()].flatMap(refusalsOfTree),
];

const refusalsOf = (application: ReadApplication): readonly string[] => {
  const where = application.name === "" ? "" : `in part ${application.name}: `;
  return [...[...application.declarations.resources.values()].flatMap(resourceRefusalsOf)].map(
    (refusal) => where + refusal,
  );
};

const resourceRefusalsOf = (resource: Resource): readonly string[] => [
  ...(isDefault(resource) ? [] : [`${resource.path}: parts other than rest, crud and sql`]),
  ...hookRefusalsOf(resource),
  ...formatRefusalsOf(resource),
];

const isDefault = (resource: Resource): boolean =>
  resource.parts.driving === DefaultPart.driving &&
  resource.parts.usecase === DefaultPart.usecase &&
  resource.parts.driven === DefaultPart.driven;
