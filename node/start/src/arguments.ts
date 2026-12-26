import { existsSync, statSync } from "node:fs";
import { parseArgs } from "node:util";
import { type Module, moduleOf } from "./code.ts";

/** Where the messages go: a broker inside the process, or the broker of a test that started the process. */
export const BrokerChoice = { memory: "memory", stdio: "stdio" } as const;
export type BrokerChoice = (typeof BrokerChoice)[keyof typeof BrokerChoice];

/** What a start needs: the weave file, the port to listen on, where 0 lets the system choose, and the broker. */
export interface StartArguments {
  readonly weave: string;
  readonly port: number;
  readonly broker: BrokerChoice;
  /** The modules of the application's handwritten code: a file for the outermost weave file, or part=file. */
  readonly code: readonly string[];
  /** The file of the invented persons, who may sign in by the key that the start prints. */
  readonly persons?: string;
  /** The folder of another page, which the start serves at /ui/ in place of the own one. */
  readonly page?: string;
  /** Whether agents may use the application, by the Model Context Protocol at /mcp. */
  readonly mcp: boolean;
  /** Whether to say what is wrong with the files, and to start nothing. */
  readonly isCheck?: boolean;
  /** The file of the scenarios to play in place of a start. */
  readonly scenarios?: string;
}

const BROKERS: readonly BrokerChoice[] = Object.values(BrokerChoice);

const HIGHEST_PORT = 65_535;

const DIGITS = /^\d+$/;

const USAGE =
  "Usage: hexagon-start --weave <weave.yaml> [--port <number>] [--broker memory|stdio] [--code [<part>=]<module>]... [--persons <persons.yaml>] [--mcp] [--page <folder>],\nor hexagon-start --weave <weave.yaml> --check | --scenarios <scenarios.yaml> [--code [<part>=]<module>]...";

/**
 * The arguments of the command line, or the text that tells the person what is wrong with them.
 * A wrong command line is expected input, so it is answered, not thrown.
 */
export const startArgumentsOf = (commandLine: readonly string[]): StartArguments | string => {
  try {
    const { values } = parseArgs({
      args: [...commandLine],
      options: {
        weave: { type: "string" },
        port: { type: "string", default: "0" },
        broker: { type: "string", default: BrokerChoice.memory },
        code: { type: "string", multiple: true, default: [] },
        persons: { type: "string" },
        page: { type: "string", multiple: true },
        mcp: { type: "boolean", default: false },
        check: { type: "boolean", default: false },
        scenarios: { type: "string" },
      },
      strict: true,
    });
    const startArguments = argumentsOfValues(values.weave, values.port, values.broker);
    const withModules =
      typeof startArguments === "string" ? startArguments : withCode(startArguments, values.code);
    const withPeople =
      typeof withModules === "string" ? withModules : withPersons(withModules, values.persons);
    // The folder is judged at the start, as Java judges it, so a missing one is named in the words of the page.
    // Java takes the first folder that is named, so a second one is never read.
    const page = values.page?.[0];
    if (typeof withPeople === "string") {
      return withPeople;
    }
    const withAgents = {
      ...withPeople,
      mcp: values.mcp,
      ...(values.check ? { isCheck: true } : {}),
      ...(values.scenarios === undefined ? {} : { scenarios: values.scenarios }),
    };
    return page === undefined ? withAgents : { ...withAgents, page };
  } catch (error) {
    return `${String(error instanceof Error ? error.message : error)}\n${USAGE}`;
  }
};

const argumentsOfValues = (
  weave: string | undefined,
  portText: string,
  brokerText: string,
): StartArguments | string => {
  if (weave === undefined || weave === "") {
    return `The weave file is missing.\n${USAGE}`;
  }
  if (!existsSync(weave)) {
    return `The weave file ${weave} does not exist.\n${USAGE}`;
  }
  // Number alone would take "", "1e3" and "0x50" for ports, so only digits pass.
  const port = DIGITS.test(portText) ? Number(portText) : Number.NaN;
  if (!Number.isInteger(port) || port > HIGHEST_PORT) {
    return `The port must be a whole number from 0 to ${HIGHEST_PORT}, not ${portText}.\n${USAGE}`;
  }
  const broker = BROKERS.find((choice) => choice === brokerText);
  if (broker === undefined) {
    return `The broker must be ${BROKERS.join(" or ")}, not ${brokerText}.\n${USAGE}`;
  }
  return { weave, port, broker, code: [], mcp: false };
};

const repeatsAnEarlierPart = (module: Module, position: number, modules: readonly Module[]): boolean =>
  modules.slice(0, position).some((earlier) => earlier.part === module.part);

const withCode = (startArguments: StartArguments, code: readonly string[]): StartArguments | string => {
  const modules = code.map(moduleOf);
  const missing = modules.find((module) => !existsSync(module.file) || !statSync(module.file).isFile());
  if (missing !== undefined) {
    return `The code ${missing.file} is no file.\n${USAGE}`;
  }
  const twice = modules.find(repeatsAnEarlierPart);
  if (twice !== undefined) {
    const whose = twice.part === "" ? "the weave file" : `the part ${twice.part}`;
    return `The code of ${whose} is given twice.\n${USAGE}`;
  }
  return { ...startArguments, code };
};

const withPersons = (
  startArguments: StartArguments,
  persons: string | undefined,
): StartArguments | string => {
  if (persons === undefined) {
    return startArguments;
  }
  if (!existsSync(persons) || !statSync(persons).isFile()) {
    return `The persons ${persons} are no file.\n${USAGE}`;
  }
  return { ...startArguments, persons };
};
