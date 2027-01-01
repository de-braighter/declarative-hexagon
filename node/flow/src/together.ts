import {
  actionNamed,
  elementTextsOf,
  IDS,
  type JsonObject,
  memberOf,
  type Resource,
  segmentOf,
} from "@de-braighter/hexagon-core";
import { withoutMember } from "./exact-member.ts";
import type { OutEvents } from "./out-events.ts";
import { Problem } from "./problem.ts";
import type { Store } from "./store.ts";
import type { Tags } from "./tags.ts";
import type { ActRequest, ActTogetherRequest } from "./use-case-port.ts";

/** Each write builds on the item as the action has read it, so a caller need not know its version. */
const ANY_VERSION: Tags = { revisions: [], isAny: true };

/** What an action with several items works with. */
interface Parts {
  readonly resource: Resource;
  readonly driven: Store;
  readonly outEvents: OutEvents;
  /** The action with one item. */
  readonly act: (request: ActRequest) => Promise<JsonObject>;
}

/**
 * The use case of an action with several items, in the order in which the caller names them. Everything is stored
 * together, and the first refusal refuses all. What it announces goes out once all is stored.
 */
export const actionsTogetherOf =
  ({ resource, driven, outEvents, act }: Parts) =>
  async ({ operation, person, input }: ActTogetherRequest): Promise<readonly JsonObject[]> => {
    const { transact } = driven;
    if (transact === undefined) {
      // The checks of the start have refused a store that cannot do it.
      throw new Error(`${resource.path}: the store cannot keep several changes together`);
    }
    const name = segmentOf(operation);
    const given = givenToEach(resource, name, input);
    const request = {
      operation: actionNamed(name),
      person,
      ...(given === undefined ? {} : { input: given }),
      ...(resource.versioning.expected ? { expected: ANY_VERSION } : {}),
    };
    const all = async (): Promise<readonly JsonObject[]> => {
      const items: JsonObject[] = [];
      for (const id of elementTextsOf(memberOf(input, IDS))) {
        items.push(await act({ ...request, id }).catch((error: unknown) => refuseFor(id, error)));
      }
      return items;
    };
    return outEvents.together(() => transact(all));
  };

/** What the action takes beside the id, or nothing where the contract lets a caller leave it out and it did. */
export const givenToEach = (resource: Resource, action: string, body: JsonObject): JsonObject | undefined => {
  const asked = resource.actions.get(action)?.input;
  const given = withoutMember(body, IDS);
  return asked !== undefined && (asked.isRequired || Object.keys(given).length > 0) ? given : undefined;
};

/** The same refusal, which also says at which item it came. */
const refuseFor = (id: string, error: unknown): never => {
  if (error instanceof Problem) {
    throw new Problem(error.status, `Item ${id}: ${error.message}`, error.errors);
  }
  throw error;
};
