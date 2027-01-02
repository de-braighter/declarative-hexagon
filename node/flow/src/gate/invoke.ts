import {
  isTogether,
  type Json,
  type JsonObject,
  type Operation,
  Operations,
  segmentOf,
} from "@de-braighter/hexagon-core";
import { withExactMember } from "../exact-member.ts";
import type { Person } from "../person.ts";
import { Problem } from "../problem.ts";
import { HttpStatus } from "../status.ts";
import type { Tags } from "../tags.ts";
import type { ActRequest, ActTogetherRequest, Request, UseCases } from "../use-case-port.ts";
import type { Served } from "./route.ts";
import { checkAsked, checkWritten, unseenBy } from "./seen.ts";

/** What a call answers: an item or a list of items, the count of all items, and the revision for the ETag. */
export interface Outcome {
  readonly answer?: Json;
  readonly total?: number;
  readonly revision?: string;
}

/**
 * What a caller sends with a call, read only once it is clear that this person may do it: the parameters of a list,
 * the item to create or store, or the input of an action, the id of the item, and the versions of the item the caller has seen.
 */
export interface CallInput {
  readonly id?: string;
  /** Throws the Problem of an input that this protocol does not take, before anything of it is read. */
  readonly check: () => void;
  readonly isGiven: boolean;
  readonly read: () => JsonObject;
  readonly expectedTags: () => Tags | undefined;
}

/** Asks the use cases of the resource and gives back what it answers, whoever comes in, by HTTP or a door. */
export const invoke = async (
  served: Served,
  operation: Operation,
  input: CallInput,
  person: Person | undefined,
): Promise<Outcome> => {
  const { resource, adapter } = served;
  const unseen = unseenBy(resource, person);
  const who = { person, ...(unseen.length === 0 ? {} : { unseen }) };
  const itemOf = (): JsonObject => {
    const item = input.read();
    checkWritten(item, unseen, person);
    return item;
  };
  const id = input.id ?? "";
  // The versions are read only where the contract protects the item, as only there they mean anything.
  const expectedTagsOf = (): Tags | undefined =>
    resource.versioning.expected ? input.expectedTags() : undefined;
  switch (operation.name) {
    case Operations.list.name: {
      const parameters = input.read();
      checkAsked(parameters, unseen, person);
      const page = await adapter.list({ ...who, parameters });
      return { answer: page.items, ...(resource.countsTotal ? { total: page.total } : {}) };
    }
    case Operations.read.name: {
      const { item, revision } = await adapter.read({ ...who, id });
      return {
        answer: item,
        ...(revision === undefined || !resource.versioning.answered ? {} : { revision }),
      };
    }
    case Operations.create.name:
      return { answer: await adapter.create({ ...who, item: itemOf() }) };
    case Operations.update.name: {
      // The answer has no ETag: RFC 9110 does not allow one here, as the application may have changed the item.
      const item = withExactMember(itemOf(), "id", id);
      return { answer: await adapter.update({ ...who, item, expected: expectedTagsOf() }) };
    }
    case Operations.delete.name:
      await adapter.delete({ ...who, id, expected: expectedTagsOf() });
      return {};
    default:
      return { answer: await actingOf(served, operation, input, { ...who, id, expected: expectedTagsOf }) };
  }
};

/** Who acts on which item. */
interface Acting extends Request {
  readonly id: string;
  /** The versions are read only for an action with one item. */
  readonly expected: () => Tags | undefined;
}

/** What an action answers: the item, or all items of one with several. */
const actingOf = (
  served: Served,
  operation: Operation,
  input: CallInput,
  { id, expected, ...who }: Acting,
): Promise<Json> =>
  isTogether(operation)
    ? actTogetherOn(served.adapter, { operation, ...who, input: input.read() })
    : actOn(served.adapter, {
        operation,
        ...who,
        id,
        expected: expected(),
        input: givenTo(served, operation, input),
      });

/** What the caller gives to an action, where the contract lets it give anything. */
const givenTo = (served: Served, operation: Operation, input: CallInput): JsonObject | undefined => {
  const asked = served.resource.actions.get(segmentOf(operation))?.input;
  return asked !== undefined && (asked.isRequired || input.isGiven) ? input.read() : undefined;
};

/** The action with several items, which a resource has where its contract offers one. */
export const actTogetherOn = (
  useCases: UseCases,
  request: ActTogetherRequest,
): Promise<readonly JsonObject[]> => {
  if (useCases.actTogether === undefined) {
    throw new Problem(HttpStatus.notImplemented, "The Node.js build does not carry out actions here");
  }
  return useCases.actTogether(request);
};

/** The action of the use cases; a resource whose use cases carry out no action has none in its contract. */
export const actOn = (useCases: UseCases, request: ActRequest): Promise<JsonObject> => {
  if (useCases.act === undefined) {
    throw new Problem(HttpStatus.notImplemented, "The Node.js build does not carry out actions here");
  }
  return useCases.act(request);
};
