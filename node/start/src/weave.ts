import {
  applicationOf,
  describeApplication,
  type ReadApplication,
  raiseClaims,
} from "@de-braighter/hexagon-core";
import type { Broker } from "@de-braighter/hexagon-messages";
import type { Served, ServedPlace, SignIn } from "@de-braighter/hexagon-rest";
import { compileRules } from "@de-braighter/hexagon-rules";
import type { Database } from "@de-braighter/hexagon-sql";
import { checkApplication } from "./checked-application.ts";
import { type Code, NO_CODE } from "./code.ts";
import { type BuildInputs, servedPlaceOf } from "./served-place.ts";
import { type Stores, storesOf } from "./stores.ts";

/** What this build serves over HTTP of a weave file: its resources by path, its parts by place, and what ends it. */
export interface ServedApplication extends ServedPlace {
  readonly servedByPath: ReadonlyMap<string, Served>;
  /** The calls that exist inside and that the whole application does not offer to the outside. */
  readonly hiddenCalls: ReadonlySet<string>;
  /** Who knows the person behind a request, where the application has a sign-in. */
  readonly signIn?: SignIn;
  close(): Promise<void>;
}

/**
 * The resources of a weave file and of the files it is made of, each with its parts: REST, messages, the use cases
 * with their hooks, and a store. Raises the problems of the files, and refuses what this build cannot serve yet.
 */
export const servedApplicationOf = async (
  weaveFile: string,
  broker: Broker,
  database: Database,
  says: (line: string) => void,
  code: Code = NO_CODE,
  signIn?: SignIn,
): Promise<ServedApplication> => {
  const application = applicationOf(weaveFile, "", [], compileRules);
  raiseClaims(application, weaveFile);
  // As in Java, the description judges the files only once each of them reads without a problem of its own.
  const description = isSound(application)
    ? describeApplication(application, weaveFile, compileRules)
    : undefined;
  checkApplication(application, code, signIn?.paths);
  const stores = await storesOf(weaveFile, application, database, says);
  const served = servedOf(application, { broker, storeOf: stores.storeOf, code }, stores);
  const hiddenCalls = description?.hidden ?? new Set<string>();
  return { ...served, hiddenCalls, ...(signIn === undefined ? {} : { signIn }), close: stores.close };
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

const isSound = (application: ReadApplication): boolean =>
  application.declarations.problems.length === 0 && [...application.parts.values()].every(isSound);
