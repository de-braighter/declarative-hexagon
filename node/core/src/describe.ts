import { dirname, relative, resolve } from "node:path";
import { applicationOf, claimsOf, type ReadApplication } from "./application.ts";
import { breaksOf, type Description } from "./description.ts";
import { descriptionOf } from "./description-of.ts";
import { isFile } from "./files.ts";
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
  return describeRead(application, compileRules, []);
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
    problems.push(...breaksOfContract(application, description, resolve(contract), { compileRules, chain }));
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
  if (!isFile(target)) {
    return [`implements: there is no weave file at ${target}`];
  }
  const name = relative(dirname(application.file), target);
  if (chain.includes(target)) {
    return [`implements ${name}: leads back to itself`];
  }
  try {
    const contract = describeRead(
      applicationOf(target, "", [application.file], compileRules),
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
