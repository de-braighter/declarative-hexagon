import { DefaultPart, Raised, type ReadApplication, type Resource } from "@de-braighter/hexagon-core";
import { migrationStoreProblemsOf, storageProblemsOf } from "@de-braighter/hexagon-sql";
import type { Drawn, PageFiles } from "@de-braighter/hexagon-ui";
import { type Code, hooksOfPart } from "./code.ts";
import { declaredDocumentsOf } from "./documents/declared-documents.ts";
import { hookRefusalsOf } from "./hook-problems.ts";
import { migrationsFileOf } from "./migrations-file.ts";
import { choiceProblemsOf, OFFERS, type PlacesByOffer } from "./offers.ts";
import { keptResourcesOf, ownStoreProblemsOf } from "./own-stores.ts";
import { pageProblemsOf, pagesOfWhole } from "./page-problems.ts";
import { pathProblemsOf, personProblemsOf } from "./sign-in-problems.ts";
import { formatRefusalsOf, startProblemsOf } from "./start-problems.ts";

/**
 * Raises the problems of every file of the application and of the place where it runs, and refuses what this build
 * cannot serve yet. Every file is checked before the first one is built, so a mistake in one leaves no other half
 * started, as in the Java build.
 * @param signInPaths the paths of the application's sign-in, or undefined where it has none
 * @param doorPaths the paths of the other doors of the application, such as the one for agents
 * @param offers what the weave files can choose with set
 */
export const checkApplication = (
  application: ReadApplication,
  code: Code,
  signInPaths: ReadonlySet<string> | undefined,
  drawn: Drawn,
  doorPaths: readonly string[] = [],
  offers: PlacesByOffer = OFFERS,
): PageFiles["files"] => {
  const files = checkedPagesOf(application, code, drawn, offers);
  raise(application.file, [
    ...personProblemsOf(application, signInPaths !== undefined),
    ...pathProblemsOf(application, signInPaths, [...files.keys()], doorPaths),
  ]);
  checkPersonsOfParts(application, signInPaths !== undefined);
  checkServed(application, code);
  return files;
};

/**
 * The problems of the files alone, whoever will run them: whether somebody can sign in, and at which paths, belongs
 * to the place where the application runs, so nothing is said of it, as in Java's check.
 */
export const checkFiles = (application: ReadApplication, code: Code, drawn: Drawn): void => {
  checkedPagesOf(application, code, drawn, OFFERS);
  checkServed(application, code);
};

/**
 * Raises the problems of every file of the application, each with its own file.
 * @returns the files of the pages of the whole application
 */
const checkedPagesOf = (
  application: ReadApplication,
  code: Code,
  drawn: Drawn,
  offers: PlacesByOffer,
): PageFiles["files"] => {
  raise(application.file, choiceProblemsOf(application, offers));
  checkRunnable(application);
  checkFile(application, code, drawn);
  const { files, problems } = pagesOfWhole(application, drawn);
  raise(application.file, problems);
  return files;
};

/** Refuses what this build cannot serve yet, so nobody takes it for the whole, and code of a part that is not there. */
const checkServed = (application: ReadApplication, code: Code): void => {
  const refusals = refusalsOfTree(application);
  if (refusals.length > 0) {
    raise(`${application.file}: the Node.js build cannot serve this yet`, refusals);
  }
  // The Java build is given its code by a function of the part's name, so it has no such problem to come first.
  checkCodeOfParts(application, code);
};

/** Raises the problems, if there are any, as the problems of the file. */
export const raise = (file: string, problems: readonly string[]): void => {
  if (problems.length > 0) {
    throw new Raised(file, problems);
  }
};

const checkCodeOfParts = (application: ReadApplication, code: Code): void => {
  const names = new Set(partNamesOf(application));
  const named = new Set([...code.hooksByPart.keys(), ...(code.storesByPart?.keys() ?? [])]);
  const namesWithoutPart = [...named].filter((name) => name !== "" && !names.has(name));
  raise(
    application.file,
    namesWithoutPart.map((name) => `the code names the part ${name}, which the application does not have`),
  );
};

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
 * then its page, which is drawn only once the rest is right.
 */
const checkFile = (application: ReadApplication, code: Code, drawn: Drawn): void => {
  const resources = [...application.declarations.resources.values()];
  const ownProblems = [
    ...application.declarations.problems,
    ...startProblemsOf(resources, hooksOfPart(code, application.name)),
    ...ownStoreProblemsOf(application, code),
  ];
  // A document shows an item of the contract, so the declarations have to be right first.
  const checkProblems =
    ownProblems.length > 0 ? ownProblems : declaredDocumentsOf(application.declarations).problems;
  const migrations = migrationsFileOf(application);
  const kept = keptResourcesOf(application, code);
  const noStore = migrationStoreProblemsOf(kept, migrations);
  const problems =
    checkProblems.length > 0 || noStore.length > 0
      ? [...checkProblems, ...noStore]
      : storageProblemsOf(kept, migrations);
  raise(application.file, problems);
  raise(application.file, pageProblemsOf(application, drawn));
  for (const part of application.parts.values()) {
    checkFile(part, code, drawn);
  }
};

/** The sign-in of the whole application says to its parts too who asks, so without one no part can ask for a person. */
const checkPersonsOfParts = (application: ReadApplication, hasSignIn: boolean): void => {
  for (const part of application.parts.values()) {
    raise(part.file, personProblemsOf(part, hasSignIn));
    checkPersonsOfParts(part, hasSignIn);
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
