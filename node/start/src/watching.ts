import type { ReadApplication } from "@de-braighter/hexagon-core";
import type { Audit, Gate } from "@de-braighter/hexagon-flow";
import type { MessageWitness } from "@de-braighter/hexagon-messages";
import { type KeepRecording, sqlAuditOf, sqlRecordingsOf } from "@de-braighter/hexagon-sql";
import { recordingGateOf } from "./recording.ts";
import type { Stores } from "./stores.ts";
import { auditedStoreOf, notingStoreOf } from "./watched-stores.ts";

/** Keeps the audit in the tables beside the items, so that no change is without its entry. */
export const BESIDE_THE_ITEMS = "beside the items";

/** What whoever runs an application wants to know of its work. */
export interface Watching {
  readonly witnessOf?: ((part: string) => MessageWitness) | undefined;
  /** Where an entry of each change goes, if anywhere. */
  readonly audit?: Audit | typeof BESIDE_THE_ITEMS | undefined;
  /** Whether the last calls are kept with all that they held. */
  readonly recordsCalls?: boolean | undefined;
}

/** An application that somebody watches. */
export interface Watched {
  readonly storeOf: Stores["storeOf"];
  gateOf(gate: Gate): Gate;
  /** Ends once everything that was seen is kept. */
  stop(): Promise<void>;
}

/** Puts what is watched around the stores and the gate, and says what cannot be. */
export const watchedOf = async (
  application: ReadApplication,
  stores: Stores,
  { audit, recordsCalls }: Watching,
  says: (line: string) => void,
): Promise<Watched> => {
  const parts = partsOf(application);
  const auditByPart = await auditByPartOf(parts, stores, audit, says);
  const recorder = recordsCalls === true ? await recorderOf(parts, stores, says) : undefined;
  return {
    storeOf: (part, resource) => {
      const store = stores.storeOf(part, resource);
      const noted = recorder === undefined ? store : notingStoreOf(store, part, resource);
      const kept = auditByPart.get(part);
      return kept === undefined ? noted : auditedStoreOf(noted, { part, resource: resource.path }, kept);
    },
    gateOf: (gate) => (recorder === undefined ? gate : recordingGateOf(gate, recorder.keep)),
    stop: async () => recorder?.stop(),
  };
};

/** The application and everything that it is made of. */
const partsOf = (application: ReadApplication): readonly ReadApplication[] => [
  application,
  ...[...application.parts.values()].flatMap(partsOf),
];

const auditByPartOf = async (
  parts: readonly ReadApplication[],
  stores: Stores,
  audit: Watching["audit"],
  says: (line: string) => void,
): Promise<ReadonlyMap<string, Audit>> => {
  const auditByPart = new Map<string, Audit>();
  for (const { name, declarations } of audit === undefined ? [] : parts) {
    const connections = stores.connectionsOf(name);
    if (audit !== undefined && audit !== BESIDE_THE_ITEMS) {
      auditByPart.set(name, audit);
    } else if (connections !== undefined) {
      auditByPart.set(name, await sqlAuditOf(connections));
    } else if (declarations.resources.size > 0) {
      const paths = [...declarations.resources.keys()].join(", ");
      says(`Nothing keeps an audit of ${paths}, since these items do not lie in the database`);
    }
  }
  return auditByPart;
};

/** Keeps the recordings one after another, beside the calls and not in their way. */
interface Recorder {
  readonly keep: (recording: Parameters<KeepRecording>[0]) => void;
  stop(): Promise<void>;
}

/** While the database is slower than the calls, no more than this wait in the memory. */
const MOST_WAITING = 50;

const recorderOf = async (
  parts: readonly ReadApplication[],
  stores: Stores,
  says: (line: string) => void,
): Promise<Recorder | undefined> => {
  const [connections] = parts.flatMap(({ name }) => stores.connectionsOf(name) ?? []);
  if (connections === undefined) {
    says("No call is recorded, since the application has no database");
    return undefined;
  }
  const keepRecording = await sqlRecordingsOf(connections);
  let last = Promise.resolve();
  let waiting = 0;
  const keepNext = async (recording: Parameters<KeepRecording>[0]): Promise<void> => {
    try {
      await keepRecording(recording);
    } catch (error) {
      says(`A call is not recorded: ${error instanceof Error ? error.message : String(error)}`);
    } finally {
      waiting -= 1;
    }
  };
  return {
    keep: (recording) => {
      if (waiting < MOST_WAITING) {
        waiting += 1;
        last = last.then(() => keepNext(recording));
      }
    },
    stop: () => last,
  };
};
