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
import type { ActRequest, ActTogetherRequest, UseCases } from "../use-case-port.ts";
import type { Served } from "./route.ts";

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
  const id = input.id ?? "";
  // The versions are read only where the contract protects the item, as only there they mean anything.
  const expectedTagsOf = (): Tags | undefined =>
    resource.versioning.expected ? input.expectedTags() : undefined;
  switch (operation.name) {
    case Operations.list.name: {
      const page = await adapter.list({ person, parameters: input.read() });
      return { answer: page.items, ...(resource.countsTotal ? { total: page.total } : {}) };
    }
    case Operations.read.name: {
      const { item, revision } = await adapter.read({ person, id });
      return {
        answer: item,
        ...(revision === undefined || !resource.versioning.answered ? {} : { revision }),
      };
    }
    case Operations.create.name:
      return { answer: await adapter.create({ person, item: input.read() }) };
    case Operations.update.name: {
      // The answer has no ETag: RFC 9110 does not allow one here, as the application may have changed the item.
      const item = withExactMember(input.read(), "id", id);
      return { answer: await adapter.update({ person, item, expected: expectedTagsOf() }) };
    }
    case Operations.delete.name:
      await adapter.delete({ person, id, expected: expectedTagsOf() });
      return {};
    default: {
      if (isTogether(operation)) {
        return { answer: await actTogetherOn(adapter, { operation, person, input: input.read() }) };
      }
      const request = {
        operation,
        person,
        id,
        expected: expectedTagsOf(),
        input: givenTo(served, operation, input),
      };
      return { answer: await actOn(adapter, request) };
    }
  }
};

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
