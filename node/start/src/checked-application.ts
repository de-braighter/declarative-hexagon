import { DefaultPart, type ReadApplication, type Resource } from "@de-braighter/hexagon-core";
import { columnTypeProblemsOf, type Database, DatabaseKind } from "@de-braighter/hexagon-sql";
import { type Code, hooksOfPart } from "./code.ts";
import { hookRefusalsOf } from "./hook-problems.ts";
import { formatRefusalsOf, nestedRefusalsOf, startProblemsOf } from "./start-problems.ts";

/**
 * Raises the problems of every file of the application, each with its own file, and refuses what this build cannot
 * serve yet, so nobody takes it for the whole. Every file is checked before the first one is built, so a mistake in
 * one leaves no other half started, as in the Java build.
 */
export const checkApplication = (application: ReadApplication, code: Code, database: Database): void => {
  checkCodeOfParts(application, code);
  checkFile(application, code);
  const refusals = [
    ...(application.parts.size > 0 && database.kind !== DatabaseKind.memory ? ["parts with a database"] : []),
    ...refusalsOfTree(application),
  ];
  if (refusals.length > 0) {
    throw new Error(
      `${application.file}: the Node.js build cannot serve this yet:\n${refusals.map((one) => `- ${one}`).join("\n")}`,
    );
  }
};

/** Raises the problems, if there are any, as the problems of the file. */
export const raise = (file: string, problems: readonly string[]): void => {
  if (problems.length > 0) {
    throw new Error(`${file}:\n${problems.map((one) => `- ${one}`).join("\n")}`);
  }
};

const checkCodeOfParts = (application: ReadApplication, code: Code): void => {
  const names = new Set(partNamesOf(application));
  const unknown = [...code.hooksByPart.keys()].filter((name) => !names.has(name));
  raise(
    application.file,
    unknown.map((name) => `the code names the part ${name}, which the application does not have`),
  );
};

const partNamesOf = (application: ReadApplication): readonly string[] =>
  [...application.parts.values()].flatMap((part) => [part.name, ...partNamesOf(part)]);

const checkFile = (application: ReadApplication, code: Code): void => {
  const resources = [...application.declarations.resources.values()];
  const problems = startProblemsOf(resources, hooksOfPart(code, application.name));
  raise(application.file, problems.length > 0 ? problems : columnTypeProblemsOf(resources));
  for (const part of application.parts.values()) {
    checkFile(part, code);
  }
};

const refusalsOfTree = (application: ReadApplication): readonly string[] => [
  ...refusalsOf(application),
  ...[...application.parts.values()].flatMap(refusalsOfTree),
];

const refusalsOf = (application: ReadApplication): readonly string[] => {
  const where = application.name === "" ? "" : `in part ${application.name}: `;
  return [
    ...(application.declarations.ui === undefined ? [] : ["pages"]),
    ...(application.declarations.migrations === undefined ? [] : ["migrations of the tables"]),
    ...[...application.declarations.resources.values()].flatMap(resourceRefusalsOf),
  ].map((refusal) => where + refusal);
};

const resourceRefusalsOf = (resource: Resource): readonly string[] => [
  ...(isDefault(resource) ? [] : [`${resource.path}: parts other than rest, crud and sql`]),
  ...hookRefusalsOf(resource),
  ...nestedRefusalsOf(resource),
  ...formatRefusalsOf(resource),
];

const isDefault = (resource: Resource): boolean =>
  resource.parts.driving === DefaultPart.driving &&
  resource.parts.usecase === DefaultPart.usecase &&
  resource.parts.driven === DefaultPart.driven;
