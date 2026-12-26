import type { Server } from "node:http";
import type { ApplicationFiles } from "@de-braighter/hexagon-core";
import { diskFiles } from "@de-braighter/hexagon-files";
import { mcpDoorOf } from "@de-braighter/hexagon-mcp";
import { type Broker, lostTo, processBrokerOf } from "@de-braighter/hexagon-messages";
import { type Endpoint, endpointOf, type SignIn, startHttpServer } from "@de-braighter/hexagon-rest";
import { authorityOf, openIdSignInOf, providerOf } from "@de-braighter/hexagon-security";
import { DatabaseKind, databaseOf } from "@de-braighter/hexagon-sql";
import { codeOf } from "./code.ts";
import { type InventedPersons, inventedPersonsOf } from "./invented-persons.ts";
import { drawnOf } from "./page.ts";
import { rolesByNameOf } from "./persons-file.ts";
import { servedApplicationOf } from "./weave.ts";

/** What an application is started from: what the command line and the environment give the start. */
export interface HexagonOptions {
  /** The weave file of the application. */
  readonly weave: string;
  /**
   * The files that the weave file and the page lie among, such as those that a host keeps in its database; those of
   * the disk where none are given. The code and the persons belong to the process, so they stay on its disk.
   */
  readonly files?: ApplicationFiles;
  /** Where the messages go; a broker inside the process where none is given. Whoever gives one closes it. */
  readonly broker?: Broker;
  /** The variables that name the database and the provider of a sign-in, as the start reads its environment. */
  readonly environment?: Readonly<Record<string, string | undefined>>;
  /** The modules of the handwritten code: a file for the outermost weave file, or part=file. */
  readonly code?: readonly string[];
  /** The file of the invented persons, who may sign in by the key of their start. */
  readonly persons?: string;
  /** The folder of another page, served at /ui/ in place of the own one. */
  readonly page?: string;
  /** Where people reach the application, such as https://shop.example, where no sign-in names it already. */
  readonly publicAddress?: string;
  /** Whether agents may use the application at /mcp. */
  readonly mcp?: boolean;
  /** Hears what is worth knowing about the start, such as where the data lives. */
  readonly says?: (line: string) => void;
}

/** A started application, which a process serves itself or hands its requests to. */
export interface Hexagon {
  /** Answers a request as the start's own server answers it, for a process that has a server of its own. */
  readonly endpoint: Endpoint;
  readonly signIn?: SignIn;
  readonly persons?: InventedPersons;
  /**
   * Serves the application at the port, where 0 lets the system choose.
   * @param host the address of this machine to listen on; without it only this machine reaches the application
   */
  listen(port: number, host?: string): Promise<Server>;
  /** Whether the tables are still those of the start. If not, the application answers no more calls about its data. */
  isCurrent(): boolean;
  /** Receives no other message from outside the process and ends once those under way are handled. */
  stopReceiving(): Promise<void>;
  close(): Promise<void>;
}

const sayNothing = (): void => undefined;

/** The invented persons of the file, where it names one; a sign-in at a provider leaves no room for them. */
const inventedPersonsOfFile = (
  file: string | undefined,
  signIn: SignIn | undefined,
  says: (line: string) => void,
): InventedPersons | undefined => {
  if (file === undefined) {
    return undefined;
  }
  if (signIn !== undefined) {
    throw new Error("Either persons sign in at a provider, or they are invented");
  }
  const persons = inventedPersonsOf(rolesByNameOf(file));
  says("The persons are invented: whoever knows the key can be any of them");
  return persons;
};

/**
 * Starts the application of a weave file inside this process, as the command hexagon-start does, so that another
 * program can embed it. Throws what is wrong with the files or the environment, in the words of the start.
 */
export const hexagonOf = async (options: HexagonOptions): Promise<Hexagon> => {
  const says = options.says ?? sayNothing;
  const files = options.files ?? diskFiles;
  const environment = options.environment ?? {};
  const provider = providerOf(environment);
  const ownSignIn = provider === undefined ? undefined : await openIdSignInOf(provider);
  const persons = inventedPersonsOfFile(options.persons, ownSignIn, says);
  const signIn = persons?.signIn ?? ownSignIn;
  const drawn = drawnOf(options.page === undefined ? undefined : { files, path: options.page });
  const database = databaseOf(environment, provider !== undefined);
  says(
    database.kind === DatabaseKind.memory
      ? "The data lives in memory and is gone when the application ends"
      : "The data goes to PostgreSQL",
  );
  const doors = options.mcp === true ? [mcpDoorOf()] : [];
  const code = await codeOf(options.code ?? []);
  const application = await servedApplicationOf(
    { files, path: options.weave },
    options.broker ?? processBrokerOf(lostTo(says)),
    database,
    says,
    code,
    signIn,
    drawn,
    doors,
  );
  const address = signIn?.address ?? options.publicAddress;
  const authority = address === undefined ? undefined : authorityOf(address);
  const endpoint = endpointOf(application.servedByPath, application);
  return {
    endpoint,
    ...(signIn === undefined ? {} : { signIn }),
    ...(persons === undefined ? {} : { persons }),
    listen: (port, host) => startHttpServer(endpoint, port, authority, host),
    isCurrent: () => application.isCurrent(),
    stopReceiving: () => application.stopReceiving(),
    close: () => application.close(),
  };
};
