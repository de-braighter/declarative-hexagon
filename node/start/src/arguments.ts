import { existsSync } from "node:fs";
import { parseArgs } from "node:util";

/** What a start needs: the weave file, and the port to listen on, where 0 lets the system choose. */
export interface StartArguments {
  readonly weave: string;
  readonly port: number;
}

const HIGHEST_PORT = 65_535;

const DIGITS = /^\d+$/;

const USAGE = "Usage: hexagon-start --weave <weave.yaml> [--port <number>]";

/**
 * The arguments of the command line, or the text that tells the person what is wrong with them.
 * A wrong command line is expected input, so it is answered, not thrown.
 */
export const startArgumentsOf = (commandLine: readonly string[]): StartArguments | string => {
  try {
    const { values } = parseArgs({
      args: [...commandLine],
      options: { weave: { type: "string" }, port: { type: "string", default: "0" } },
      strict: true,
    });
    return argumentsOfValues(values.weave, values.port);
  } catch (error) {
    return `${String(error instanceof Error ? error.message : error)}\n${USAGE}`;
  }
};

const argumentsOfValues = (weave: string | undefined, portText: string): StartArguments | string => {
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
  return { weave, port };
};
