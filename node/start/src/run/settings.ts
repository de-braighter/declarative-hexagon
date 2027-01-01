import { BrokerVariable, natsAddressOf } from "@de-braighter/hexagon-nats";
import { providerOf, SignInVariable } from "@de-braighter/hexagon-security";
import { DatabaseKind, DatabaseVariable, databaseOf } from "@de-braighter/hexagon-sql";
import { todayOf } from "../today.ts";
import { type Environment, startVariablesOf } from "./start-variables.ts";
import { addressProblemOf, numberOf, wordOf } from "./values.ts";

/** Whom the application listens to: this machine only, or every address of it. */
export const Listen = { local: "local", all: "all" } as const;
export type Listen = (typeof Listen)[keyof typeof Listen];

/** How a line of the log is written: as a text for a person, or as an object of JSON for a program. */
export const LogFormat = { text: "text", json: "json" } as const;
export type LogFormat = (typeof LogFormat)[keyof typeof LogFormat];

/** The words of a variable that turns something on. */
const Switch = { on: "on", off: "off" } as const;

/** What the environment says about a package that runs in it. */
export interface Settings {
  readonly port: number;
  /** Where the application says how it is, where the environment asks for it. */
  readonly healthPort?: number;
  readonly listen: Listen;
  readonly publicAddress?: string;
  readonly stopSeconds: number;
  /** How many bytes a request may hold, where the environment says it. */
  readonly maxRequestBytes?: number;
  /** Whether the log holds every call and every message, where the environment says it. */
  readonly logsCalls?: boolean;
  /** Whether the database keeps who changed what, where the environment says it. */
  readonly keepsAudit?: boolean;
  /** Whether the database keeps the last calls with all that they held, where the environment says it. */
  readonly recordsCalls?: boolean;
  /** The variables of the database, of the broker and of the sign-in, as the start of a weave file reads them. */
  readonly start: Environment;
}

/** The variables that only the run of a package reads. */
export const RunVariable = {
  port: "PORT",
  healthPort: "HEALTH_PORT",
  listen: "LISTEN",
  publicAddress: "PUBLIC_ADDRESS",
  stopSeconds: "STOP_SECONDS",
  maxRequestBytes: "MAX_REQUEST_BYTES",
  logFormat: "LOG_FORMAT",
  logCalls: "LOG_CALLS",
  audit: "AUDIT",
  recordCalls: "RECORD_CALLS",
} as const;

const DEFAULT_PORT = 8080;
const HIGHEST_PORT = 65_535;
const DEFAULT_STOP_SECONDS = 20;
const MOST_STOP_SECONDS = 3600;
/** 256 MiB. A request lies in memory as a whole, and neither build holds a text of any length. */
const MOST_REQUEST_BYTES = 268_435_456;

/** The settings of an environment, or every problem in it. */
export const settingsOf = (
  environment: Environment,
): { readonly settings: Settings } | { readonly problems: readonly string[] } => {
  const problems: string[] = [];
  const port = numberOf(environment, RunVariable.port, HIGHEST_PORT, problems) ?? DEFAULT_PORT;
  const healthPort = numberOf(environment, RunVariable.healthPort, HIGHEST_PORT, problems);
  const listen = wordOf(environment, RunVariable.listen, Object.values(Listen), problems) ?? Listen.local;
  const stopSeconds =
    numberOf(environment, RunVariable.stopSeconds, MOST_STOP_SECONDS, problems) ?? DEFAULT_STOP_SECONDS;
  const maxRequestBytes = numberOf(environment, RunVariable.maxRequestBytes, MOST_REQUEST_BYTES, problems);
  wordOf(environment, RunVariable.logFormat, Object.values(LogFormat), problems);
  const logCalls = wordOf(environment, RunVariable.logCalls, Object.values(Switch), problems);
  const audit = wordOf(environment, RunVariable.audit, Object.values(Switch), problems);
  const recordCalls = wordOf(environment, RunVariable.recordCalls, Object.values(Switch), problems);
  const known = startVariablesOf(environment, problems);
  const publicAddress = publicAddressOf(environment, known, problems);
  const own = withSignInAddress(known, publicAddress);
  problems.push(...openProblemsOf(own, listen, publicAddress), ...startProblemsOf(own));
  if (problems.length > 0) {
    return { problems };
  }
  return {
    settings: {
      port,
      listen,
      stopSeconds,
      start: own,
      ...(healthPort === undefined ? {} : { healthPort }),
      ...(maxRequestBytes === undefined ? {} : { maxRequestBytes }),
      ...(logCalls === undefined ? {} : { logsCalls: logCalls === Switch.on }),
      ...(audit === undefined ? {} : { keepsAudit: audit === Switch.on }),
      ...(recordCalls === undefined ? {} : { recordsCalls: recordCalls === Switch.on }),
      ...(publicAddress === undefined ? {} : { publicAddress }),
    },
  };
};

/** The format of the log, read on its own since the problems of the settings are written in it. */
export const logFormatOf = (environment: Environment): LogFormat =>
  environment[RunVariable.logFormat] === LogFormat.json ? LogFormat.json : LogFormat.text;

/** The one public address, under its own name or under that of the sign-in, which came first. */
const publicAddressOf = (
  environment: Environment,
  known: Environment,
  problems: string[],
): string | undefined => {
  const address = environment[RunVariable.publicAddress];
  const signInAddress = known[SignInVariable.address];
  if (address !== undefined && signInAddress !== undefined && address !== signInAddress) {
    problems.push(`${RunVariable.publicAddress} and ${SignInVariable.address} name different addresses`);
  }
  const problem = address === undefined ? undefined : addressProblemOf(RunVariable.publicAddress, address);
  if (problem !== undefined) {
    problems.push(problem);
  }
  return address ?? signInAddress;
};

/** The sign-in knows the application by its public address, so nobody has to write it twice. */
const withSignInAddress = (known: Environment, publicAddress: string | undefined): Environment =>
  publicAddress === undefined || !namesSignIn(known)
    ? known
    : { ...known, [SignInVariable.address]: publicAddress };

/** Whoever is reached from outside must know its name, and must say so if the data may be lost. */
const openProblemsOf = (
  known: Environment,
  listen: Listen,
  publicAddress: string | undefined,
): readonly string[] =>
  listen === Listen.local
    ? []
    : [
        ...(publicAddress === undefined
          ? [`${RunVariable.listen}=${Listen.all} needs ${RunVariable.publicAddress}`]
          : []),
        ...((known[DatabaseVariable.address] ?? "") === ""
          ? [
              `${RunVariable.listen}=${Listen.all} needs ${DatabaseVariable.address}. Write ${DatabaseVariable.address}=memory if the data may be lost`,
            ]
          : []),
      ];

/** What the start of a weave file would refuse in these variables, found before anything has started. */
const startProblemsOf = (known: Environment): readonly string[] => [
  ...refusalOf(() => providerOf(known)),
  ...refusalOf(() => databaseOf(known, namesSignIn(known))),
  ...refusalOf(() => natsAddressOf(known)),
  ...refusalOf(() => todayOf(known)),
  ...forgetfulProblemsOf(known),
];

/** A message that is kept beside no item would be lost with the process, although another application waits for it. */
const forgetfulProblemsOf = (known: Environment): readonly string[] =>
  (known[BrokerVariable.address] ?? "") !== "" && isForgetful(known)
    ? [
        `${BrokerVariable.address} needs a ${DatabaseVariable.address} that keeps the data, since the messages are kept beside it`,
      ]
    : [];

/** Whether the data lives in memory. An address with a mistake is a problem of its own. */
const isForgetful = (known: Environment): boolean => {
  try {
    return databaseOf(known).kind === DatabaseKind.memory;
  } catch {
    return false;
  }
};

const refusalOf = (read: () => unknown): readonly string[] => {
  try {
    read();
    return [];
  } catch (error) {
    return [error instanceof Error ? error.message : String(error)];
  }
};

const namesSignIn = (known: Environment): boolean =>
  Object.values(SignInVariable).some((name) => known[name] !== undefined);
