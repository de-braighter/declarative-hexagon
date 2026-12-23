import { statSync } from "node:fs";
import { dirname, relative, resolve } from "node:path";
import { applicationOf, claimsOf, type ReadApplication } from "./application.ts";
import { breaksOf, type Description } from "./description.ts";
import { descriptionOf } from "./description-of.ts";
import { raise } from "./raised.ts";
import type { CompileRules } from "./rules-port.ts";
import { Unreadable } from "./yaml-file.ts";

/**
 * What the application says about itself to the outside: the calls and messages it offers and the messages it
 * needs. It takes no registry, because the files say it all. Raises the problems of the first file that has any.
 */
export const describe = (weaveFile: string, compileRules?: CompileRules): Description => {
  const application = applicationOf(weaveFile, "", [], compileRules);
  const problems: string[] = [];
  claimsOf(application, problems);
  raise(weaveFile, problems);
  return describeRead(application, compileRules);
};

const isFile = (path: string): boolean => statSync(path, { throwIfNoEntry: false })?.isFile() ?? false;

const describeRead = (application: ReadApplication, compileRules: CompileRules | undefined): Description => {
  raise(application.file, application.declarations.problems);
  const parts = new Map(
    [...application.parts].map(([name, part]) => [name, describeRead(part, compileRules)] as const),
  );
  const problems: string[] = [];
  const description = descriptionOf(application.declarations, parts, problems);
  for (const contract of application.declarations.keeps) {
    problems.push(...breaksOfContract(application, description, resolve(contract), compileRules));
  }
  raise(application.file, problems);
  return description;
};

/** What the application leaves out of a contract it says it implements. */
const breaksOfContract = (
  application: ReadApplication,
  description: Description,
  target: string,
  compileRules: CompileRules | undefined,
): string[] => {
  if (!isFile(target)) {
    return [`implements: there is no weave file at ${target}`];
  }
  try {
    const contract = describeRead(applicationOf(target, "", [application.file], compileRules), compileRules);
    const name = relative(dirname(application.file), target);
    return breaksOf(description, contract).map((broken) => `implements ${name}: ${broken}`);
  } catch (error) {
    if (error instanceof Unreadable) {
      return [`implements: ${target} cannot be read`];
    }
    throw error;
  }
};
