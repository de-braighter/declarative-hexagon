import {
  type ApplicationFile,
  applicationOf,
  type Description,
  deprecationsOf,
  describeApplication,
  type ReadApplication,
  raiseClaims,
} from "@de-braighter/hexagon-core";
import { type Gate, gateOf, type Served, type ServedPlace } from "@de-braighter/hexagon-flow";
import { type Broker, lostTo, type Post, postOf, processBrokerOf } from "@de-braighter/hexagon-messages";
import { type Door, type ServedFile, type SignIn, WHO_ASKS } from "@de-braighter/hexagon-rest";
import { compileRules } from "@de-braighter/hexagon-rules";
import type { Database } from "@de-braighter/hexagon-sql";
import { type Drawn, ownPage, type PageFile } from "@de-braighter/hexagon-ui";
import { checkApplication, checkFiles } from "./checked-application.ts";
import { type Code, NO_CODE } from "./code.ts";
import { dueRoundsOf } from "./due-rounds.ts";
import { offersOf, type PlacesByOffer } from "./offers.ts";
import { keepsItems } from "./own-stores.ts";
import { type BuildInputs, servedPlaceOf } from "./served-place.ts";
import { type Stores, storesOf } from "./stores.ts";
import { type Today, todayOf } from "./today.ts";
import { type Watched, type Watching, watchedOf } from "./watching.ts";

/** What this build serves over HTTP of a weave file: its resources by path, its parts by place, and what ends it. */
export interface ServedApplication extends ServedPlace {
  readonly servedByPath: ReadonlyMap<string, Served>;
  /** The one entrance from outside, which knows what the application hides. */
  readonly gate: Gate;
  /** Who knows the person behind a request, where the application has a sign-in. */
  readonly signIn?: SignIn;
  /** The files of the pages by their path, none where the application has no resource over HTTP. */
  readonly filesByPath: ReadonlyMap<string, ServedFile>;
  /** The other ways in, such as the one of agents. */
  readonly doors: readonly Door[];
  /** Whether the tables are still those of the start. */
  isCurrent(): boolean;
  /** Whether the application is made of others. */
  readonly isComposed: boolean;
  /** Receives no other message from outside the process and ends once those under way are handled. */
  stopReceiving(): Promise<void>;
  close(): Promise<void>;
}

/**
 * The resources of a weave file and of the files it is made of, each with its parts: REST, messages, the use cases
 * with their hooks, and a store. Raises the problems of the files, and refuses what this build cannot serve yet.
 */
export const servedApplicationOf = async (
  weaveFile: ApplicationFile,
  broker: Broker,
  database: Database,
  says: (line: string) => void,
  code: Code = NO_CODE,
  signIn?: SignIn,
  drawn: Drawn = ownPage(),
  doors: readonly Door[] = [],
  offers: PlacesByOffer = offersOf(broker, signIn),
  watching: Watching = {},
  today: Today = todayOf({}),
): Promise<ServedApplication> => {
  const { application, description } = readApplicationOf(weaveFile);
  const doorPaths = doors.flatMap((door) => [...door.paths]);
  const pageFiles = checkApplication(application, code, signIn?.paths, drawn, doorPaths, offers);
  const stores = await storesOf(weaveFile.path, application, database, says, code);
  const watched = await watchedOrClosed(application, stores, watching, says);
  const posts = postsOf(stores, says);
  const dueRounds = dueRoundsOf(today, says);
  const inputs: BuildInputs = {
    broker,
    insideBroker: processBrokerOf(lostTo(says)),
    storeOf: watched.storeOf,
    postOf: posts.postOf,
    code,
    dueRounds,
    witnessOf: watching.witnessOf,
  };
  const served = servedOf(application, inputs, stores);
  deprecationsOf(application).forEach(says);
  const stopReceiving = async (): Promise<void> => broker.stop?.();
  const close = async (): Promise<void> => {
    await dueRounds.stop();
    await stopReceiving();
    await posts.stop();
    await watched.stop();
    await stores.close();
  };
  await startOrClose(broker, close);
  await dueRounds.start();
  const filesByPath = new Map([...pageFiles].map(servedFileOf));
  return {
    ...served,
    gate: watched.gateOf(gateOf(served, description?.hidden)),
    filesByPath,
    doors,
    isComposed: application.parts.size > 0,
    ...(signIn === undefined ? {} : { signIn }),
    isCurrent: stores.isCurrent,
    stopReceiving,
    close,
  };
};

const watchedOrClosed = async (
  application: ReadApplication,
  stores: Stores,
  watching: Watching,
  says: (line: string) => void,
): Promise<Watched> => {
  try {
    return await watchedOf(application, stores, watching, says);
  } catch (error) {
    await stores.close();
    throw error;
  }
};

/** What sends the kept messages of every part, and what ends that. */
interface Posts {
  readonly postOf: BuildInputs["postOf"];
  stop(): Promise<void>;
}

const postsOf = (stores: Stores, says: (line: string) => void): Posts => {
  const posts: Post[] = [];
  return {
    postOf: (part, broker) => {
      const postbox = stores.postboxOf(part);
      if (postbox === undefined) {
        return undefined;
      }
      const post = postOf(postbox, broker, says);
      posts.push(post);
      return post;
    },
    stop: async () => {
      await Promise.all(posts.map((post) => post.stop()));
    },
  };
};

/** Lets a broker outside the process deliver. One that does not fit the application leaves nothing open. */
const startOrClose = async (broker: Broker, close: () => Promise<void>): Promise<void> => {
  try {
    await broker.start?.();
  } catch (error) {
    await close();
    throw error;
  }
};

/** Whether the start keeps items of the application, so that it has to know where. */
export const keepsItemsOf = (weaveFile: ApplicationFile, code: Code): boolean =>
  keepsItems(readApplicationOf(weaveFile).application, code);

/** Finds the mistakes of a weave file and of the files it is made of, without a store, a port or a message. */
export const checkWeaveFile = (weaveFile: ApplicationFile, code: Code = NO_CODE): void => {
  checkFiles(readApplicationOf(weaveFile).application, code, ownPage());
};

interface DescribedApplication {
  readonly application: ReadApplication;
  readonly description?: Description;
}

const readApplicationOf = (weaveFile: ApplicationFile): DescribedApplication => {
  const application = applicationOf(weaveFile, "", [], compileRules);
  raiseClaims(application, weaveFile.path);
  // As in Java, the description judges the files only once each of them reads without a problem of its own.
  return isSound(application)
    ? { application, description: describeApplication(application, weaveFile.path, compileRules) }
    : { application };
};

/** Whatever stops the build after the stores are open closes them, as the Java build closes every storage. */
const servedOf = (application: ReadApplication, inputs: BuildInputs, stores: Stores): ServedPlace => {
  try {
    return servedPlaceOf(application, new Map(), inputs);
  } catch (error) {
    void stores.close();
    throw error;
  }
};

/** A file of the pages as the endpoint serves it; the answer about who asks is the endpoint's own. */
const servedFileOf = ([path, file]: [string, PageFile]): [string, ServedFile] => [
  path,
  "person" in file ? WHO_ASKS : file,
];

const isSound = (application: ReadApplication): boolean =>
  application.declarations.problems.length === 0 && [...application.parts.values()].every(isSound);
