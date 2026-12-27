import {
  type Json,
  type JsonObject,
  type Operation,
  Operations,
  segmentOf,
} from "@de-braighter/hexagon-core";
import { type Person, type Tags, tagsOf, withExactMember } from "@de-braighter/hexagon-flow";
import { objectOfBody } from "./body.ts";
import { queryOf } from "./query-string.ts";
import { Header, type Request } from "./request.ts";
import { actOn } from "./rest-delegate.ts";
import type { Route } from "./route.ts";

/** What a call answers: an item or a list of items, the count of all items, and the revision for the ETag. */
export interface Outcome {
  readonly answer?: Json;
  readonly total?: number;
  readonly revision?: string;
}

/**
 * What a caller sends with a call, read only once it is clear that this person may do it: the parameters of a list,
 * the item to create or store, or the input of an action, and the versions of the item the caller has seen.
 */
export interface CallInput {
  readonly isGiven: boolean;
  readonly read: () => JsonObject;
  readonly expectedTags: () => Tags | undefined;
}

/** What a request over HTTP sends: its query for a list, else its body, and the header If-Match. */
export const inputOfRequest = (operation: Operation, request: Request): CallInput => ({
  isGiven: request.body.length > 0,
  read: () => (operation.name === Operations.list.name ? queryOf(request.query) : objectOfBody(request.body)),
  expectedTags: () => tagsOf(request.headers.get(Header.ifMatch)),
});

/** Asks the use cases of the resource and gives back what it answers, whoever comes in, by HTTP or a door. */
export const invoke = async (
  route: Route,
  operation: Operation,
  input: CallInput,
  person: Person | undefined,
): Promise<Outcome> => {
  const { resource, adapter } = route.served;
  const id = route.id ?? "";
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
      const request = {
        operation,
        person,
        id,
        expected: expectedTagsOf(),
        input: givenTo(route, operation, input),
      };
      return { answer: await actOn(adapter, request) };
    }
  }
};

/** What the caller gives to an action, where the contract lets it give anything. */
const givenTo = (route: Route, operation: Operation, input: CallInput): JsonObject | undefined => {
  const asked = route.served.resource.actions.get(segmentOf(operation))?.input;
  return asked !== undefined && (asked.isRequired || input.isGiven) ? input.read() : undefined;
};
