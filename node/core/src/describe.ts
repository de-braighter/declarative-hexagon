import { applicationOf, claimsOf, type ReadApplication } from "./application.ts";
import { breaksOf, type Description } from "./description.ts";
import { descriptionOf } from "./description-of.ts";
import { type ApplicationFile, isFile } from "./files.ts";
import { raise } from "./raised.ts";
import type { CompileRules } from "./rules-port.ts";
import { Unreadable } from "./yaml-file.ts";

/**
 * What the application says about itself to the outside: the calls and messages it offers and the messages it
 * needs. It takes no registry, because the files say it all. Raises the problems of the first file that has any.
 */
export const describe = (weaveFile: ApplicationFile, compileRules?: CompileRules): Description =>
  describeApplication(applicationOf(weaveFile, "", [], compileRules), weaveFile.path, compileRules);

/** The same for an application whose files are read already, so that a start reads each file once. */
export const describeApplication = (
  application: ReadApplication,
  weaveFile: string,
  compileRules?: CompileRules,
): Description => {
  raiseClaims(application, weaveFile);
  return describeRead(application, compileRules, []);
};

/**
 * Raises, as the problems of the outermost file, where two files claim the same requests.
 * @param weaveFile the outermost file as the caller named it, which the problems name as Java names it
 */
export const raiseClaims = (application: ReadApplication, weaveFile: string): void => {
  const problems: string[] = [];
  claimsOf(application, problems);
  raise(weaveFile, problems);
};

/** @param implementing the applications whose contract this one is, so that a circle of them is seen */
const describeRead = (
  application: ReadApplication,
  compileRules: CompileRules | undefined,
  implementing: readonly string[],
): Description => {
  raise(application.file, application.declarations.problems);
  const parts = new Map(
    [...application.parts].map(
      ([name, part]) => [name, describeRead(part, compileRules, implementing)] as const,
    ),
  );
  const problems: string[] = [];
  const description = descriptionOf(application.declarations, parts, problems);
  for (const contract of application.declarations.implements) {
    const chain = [...implementing, application.file];
    problems.push(
      ...breaksOfContract(application, description, application.files.paths.resolve(contract), {
        compileRules,
        chain,
      }),
    );
  }
  raise(application.file, problems);
  return description;
};

/** What the application leaves out of a contract it says it implements. */
const breaksOfContract = (
  application: ReadApplication,
  description: Description,
  target: string,
  { compileRules, chain }: { compileRules: CompileRules | undefined; chain: readonly string[] },
): string[] => {
  const { files } = application;
  if (!isFile({ files, path: target })) {
    return [`implements: there is no weave file at ${target}`];
  }
  const name = files.paths.relative(files.paths.dirname(application.file), target);
  if (chain.includes(target)) {
    return [`implements ${name}: leads back to itself`];
  }
  try {
    const contract = describeRead(
      applicationOf({ files, path: target }, "", [application.file], compileRules),
      compileRules,
      chain,
    );
    return breaksOf(description, contract).map((broken) => `implements ${name}: ${broken}`);
  } catch (error) {
    if (error instanceof Unreadable) {
      return [`implements: ${target} cannot be read`];
    }
    throw error;
  }
};
