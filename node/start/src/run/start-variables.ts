import { readFileSync } from "node:fs";
import { BrokerVariable } from "@de-braighter/hexagon-nats";
import { SignInVariable } from "@de-braighter/hexagon-security";
import { DatabaseVariable } from "@de-braighter/hexagon-sql";
import { TIME_ZONE } from "../today.ts";

/** The variables of an environment by their names. */
export type Environment = Readonly<Record<string, string | undefined>>;

const START_VARIABLES: readonly string[] = [
  ...Object.values(DatabaseVariable),
  ...Object.values(BrokerVariable),
  ...Object.values(SignInVariable),
  TIME_ZONE,
];

/** The variables whose value may lie in a file, which the variable with this ending names. */
const SECRET_VARIABLES: readonly string[] = [
  DatabaseVariable.password,
  BrokerVariable.password,
  SignInVariable.secret,
];
const FILE_ENDING = "_FILE";
const FILE_VARIABLES: readonly string[] = SECRET_VARIABLES.map((name) => name + FILE_ENDING);

const PREFIXES = ["DATABASE_", "BROKER_", "SIGN_IN_"] as const;

/** The variables of the database, of the broker and of the sign-in alone, with the secrets that lie in files. */
export const startVariablesOf = (environment: Environment, problems: string[]): Environment => {
  const given = START_VARIABLES.flatMap((name) =>
    environment[name] === undefined ? [] : [[name, environment[name]] as const],
  );
  const fromFiles = SECRET_VARIABLES.flatMap((name) => secretOfFile(environment, name, problems));
  return Object.fromEntries([...given, ...fromFiles]);
};

const secretOfFile = (
  environment: Environment,
  name: string,
  problems: string[],
): readonly (readonly [string, string])[] => {
  const variable = name + FILE_ENDING;
  const file = environment[variable];
  if (file === undefined) {
    return [];
  }
  if (environment[name] !== undefined) {
    problems.push(`${name} and ${variable} are both set, and only one can count`);
    return [];
  }
  try {
    // An editor ends the last line, and the end of a line belongs to no secret.
    return [[name, readFileSync(file, "utf8").replace(/\r?\n$/, "")]];
  } catch {
    problems.push(`${variable} names a file that cannot be read`);
    return [];
  }
};

/** The variables that look like one of the start and are none, so somebody may have misspelled them. */
export const unknownVariablesOf = (environment: Environment): readonly string[] =>
  Object.keys(environment)
    .filter((name) => PREFIXES.some((prefix) => name.startsWith(prefix)))
    .filter((name) => !START_VARIABLES.includes(name) && !FILE_VARIABLES.includes(name))
    .sort();
