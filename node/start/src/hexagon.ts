import type { Server } from "node:http";
import type { ApplicationFiles } from "@de-braighter/hexagon-core";
import { diskFiles } from "@de-braighter/hexagon-files";
import type { Audit, Store } from "@de-braighter/hexagon-flow";
import { mcpDoorOf } from "@de-braighter/hexagon-mcp";
import { type Broker, lostTo, processBrokerOf } from "@de-braighter/hexagon-messages";
import {
  type Endpoint,
  endpointOf,
  type RequestBytesAt,
  requestBytesIn,
  type SignIn,
  startHttpServer,
} from "@de-braighter/hexagon-rest";
import { authorityOf, openIdSignInOf, providerOf } from "@de-braighter/hexagon-security";
import { type Database, DatabaseKind, databaseOf } from "@de-braighter/hexagon-sql";
import { codeOf } from "./code.ts";
import type { Hears } from "./events.ts";
import { heardEndpointOf, notingGateOf } from "./heard-calls.ts";
import { heardMessagesOf } from "./heard-messages.ts";
import { type InventedPersons, inventedPersonsOf } from "./invented-persons.ts";
import { storesByPartOf, withStores } from "./own-stores.ts";
import { drawnOf } from "./page.ts";
import { rolesByNameOf } from "./persons-file.ts";
import { todayOf } from "./today.ts";
import type { BESIDE_THE_ITEMS } from "./watching.ts";
import { keepsItemsOf, type ServedApplication, servedApplicationOf } from "./weave.ts";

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
  /** Tells the time by which an action is due, for a test; the clock of the machine where none is given. */
  readonly clock?: () => Date;
  /** The modules of the handwritten code: a file for the outermost weave file, or part=file. */
  readonly code?: readonly string[];
  /**
   * The stores of the program itself, by the path of their resource, such as /deployments, or part=path for a resource
   * of a part; they count before those that a module of `code` exports. The start keeps nothing of such a resource, and needs no database where every resource has one. Whoever
   * gives a store closes it.
   */
  readonly stores?: ReadonlyMap<string, Store>;
  /** The file of the invented persons, who may sign in by the key of their start. */
  readonly persons?: string;
  /** The folder of another page, served at /ui/ in place of the own one. */
  readonly page?: string;
  /** Where people reach the application, such as https://shop.example, where no sign-in names it already. */
  readonly publicAddress?: string;
  /** How many bytes a request may hold, 1 MiB where nothing is said. A server of the own has to read as many. */
  readonly maxRequestBytes?: number;
  /** Whether agents may use the application at /mcp. */
  readonly mcp?: boolean;
  /** Hears what is worth knowing about the start, such as where the data lives. */
  readonly says?: (line: string) => void;
  /** Hears of every call that is answered, and of every message that is sent or received. */
  readonly hears?: Hears;
  /**
   * Where an entry goes of each change of an item: who made it, and which properties it changed. BESIDE_THE_ITEMS keeps
   * them in the database of the application, in the transaction of the change.
   */
  readonly audit?: Audit | typeof BESIDE_THE_ITEMS;
  /** Whether the database keeps the last calls with all that they held, which is for a test and not for real persons. */
  readonly recordsCalls?: boolean;
}

/** A started application, which a process serves itself or hands its requests to. */
export interface Hexagon {
  /** Answers a request as the start's own server answers it, for a process that has a server of its own. */
  readonly endpoint: Endpoint;
  /** How many bytes of a request the endpoint takes, which a server of the own has to read: more for a new file. */
  readonly requestBytesAt: RequestBytesAt;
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

/** Where nothing is kept, no address is asked for and nothing is said. */
const NO_DATABASE: Database = { kind: DatabaseKind.memory };

/** The database that the environment names, once the start has told where the data goes. */
const saidDatabaseOf = (
  environment: Readonly<Record<string, string | undefined>>,
  signsIn: boolean,
  says: (line: string) => void,
): Database => {
  const database = databaseOf(environment, signsIn);
  says(
    database.kind === DatabaseKind.memory
      ? "The data lives in memory and is gone when the application ends"
      : "The data goes to PostgreSQL",
  );
  return database;
};

const hearNothing: Hears = () => undefined;

/** What hears of the calls and the messages, which also names them to an audit. */
const hearsOf = ({ hears, audit, recordsCalls }: HexagonOptions): Hears | undefined =>
  hears ?? (audit === undefined && recordsCalls !== true ? undefined : hearNothing);

const witnessOf = (hears: Hears | undefined) =>
  hears === undefined ? undefined : (part: string) => heardMessagesOf(part, hears);

const servedEndpointOf = (
  application: ServedApplication,
  maxRequestBytes: number | undefined,
  hears: Hears | undefined,
): Endpoint => {
  const beside = { ...application, maxRequestBytes };
  if (hears === undefined) {
    return endpointOf(application.gate, beside);
  }
  const doorPaths = new Set(application.doors.flatMap(({ paths }) => [...paths]));
  return heardEndpointOf(endpointOf(notingGateOf(application.gate), beside), doorPaths, hears);
};

/**
 * Starts the application of a weave file inside this process, as the command hexagon-start does, so that another
 * program can embed it. Throws what is wrong with the files or the environment, in the words of the start.
 */
export const hexagonOf = async (options: HexagonOptions): Promise<Hexagon> => {
  const says = options.says ?? sayNothing;
  const hears = hearsOf(options);
  const files = options.files ?? diskFiles;
  const environment = options.environment ?? {};
  const provider = providerOf(environment);
  const ownSignIn = provider === undefined ? undefined : await openIdSignInOf(provider);
  const persons = inventedPersonsOfFile(options.persons, ownSignIn, says);
  const signIn = persons?.signIn ?? ownSignIn;
  const drawn = drawnOf(options.page === undefined ? undefined : { files, path: options.page });
  const doors = options.mcp === true ? [mcpDoorOf()] : [];
  const code = withStores(await codeOf(options.code ?? []), storesByPartOf(options.stores));
  const weaveFile = { files, path: options.weave };
  const isEveryStoreOwn = code.storesByPart.size > 0 && !keepsItemsOf(weaveFile, code);
  const database = isEveryStoreOwn ? NO_DATABASE : saidDatabaseOf(environment, provider !== undefined, says);
  const application = await servedApplicationOf(
    weaveFile,
    options.broker ?? processBrokerOf(lostTo(says)),
    database,
    says,
    code,
    signIn,
    drawn,
    doors,
    undefined,
    { witnessOf: witnessOf(hears), audit: options.audit, recordsCalls: options.recordsCalls },
    todayOf(environment, options.clock),
  );
  const address = signIn?.address ?? options.publicAddress;
  const authority = address === undefined ? undefined : authorityOf(address);
  const { maxRequestBytes } = options;
  const endpoint = servedEndpointOf(application, maxRequestBytes, hears);
  const requestBytesAt = requestBytesIn(application.gate, maxRequestBytes);
  return {
    endpoint,
    ...(signIn === undefined ? {} : { signIn }),
    ...(persons === undefined ? {} : { persons }),
    listen: (port, host) => startHttpServer(endpoint, port, { publicHost: authority, host, requestBytesAt }),
    requestBytesAt,
    isCurrent: () => application.isCurrent(),
    stopReceiving: () => application.stopReceiving(),
    close: () => application.close(),
  };
};
