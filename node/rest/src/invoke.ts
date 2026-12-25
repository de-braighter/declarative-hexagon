import {
  type Json,
  type JsonObject,
  type Operation,
  Operations,
  segmentOf,
} from "@de-braighter/hexagon-core";
import {
  type Call,
  callForPersonOf,
  type IdCall,
  type ItemCall,
  type ListCall,
  type Person,
  type Tags,
  tagsOf,
  withExactMember,
} from "@de-braighter/hexagon-flow";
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

/** Sends a call through the parts of the resource and gives back what it answers, whoever comes in, by HTTP or a door. */
export const invoke = async (
  route: Route,
  operation: Operation,
  input: CallInput,
  person: Person | undefined,
): Promise<Outcome> => {
  const { resource, adapter } = route.served;
  // Every call goes out for the person who sends the request, so each part and hook knows who acts.
  const callFor = <Input, Output>(called: Operation, input: Input): Call<Input, Output> =>
    callForPersonOf(called, input, person);
  const id = route.id ?? "";
  // The versions are read only where the contract protects the item, as only there they mean anything.
  const expectedTagsOf = (): Tags | undefined =>
    resource.versioning.expected ? input.expectedTags() : undefined;
  switch (operation.name) {
    case Operations.list.name: {
      const call: ListCall = callFor(operation, { parameters: input.read() });
      await adapter.list(call);
      const page = call.output ?? { items: [], total: 0 };
      return { answer: page.items, ...(resource.countsTotal ? { total: page.total } : {}) };
    }
    case Operations.read.name: {
      const call: IdCall = callFor(operation, id);
      await adapter.read(call);
      const revision = resource.versioning.answered ? call.revision : undefined;
      return { ...answerOf(call.output), ...(revision === undefined ? {} : { revision }) };
    }
    case Operations.create.name: {
      const call: ItemCall = callFor(operation, input.read());
      await adapter.create(call);
      return answerOf(call.output);
    }
    case Operations.update.name: {
      // The answer has no ETag: RFC 9110 does not allow one here, as the application may have changed the item.
      const call: ItemCall = withExpected(
        callFor(operation, withExactMember(input.read(), "id", id)),
        expectedTagsOf(),
      );
      await adapter.update(call);
      return answerOf(call.output);
    }
    case Operations.delete.name: {
      const call: IdCall = withExpected(callFor(operation, id), expectedTagsOf());
      await adapter.delete(call);
      return {};
    }
    default:
      return act(route, withExpected(callFor(operation, id), expectedTagsOf()), input);
  }
};

/** Carries out an action, with what the caller gives where the contract lets it give anything. */
const act = async (route: Route, call: IdCall, input: CallInput): Promise<Outcome> => {
  const { resource, adapter } = route.served;
  const asked = resource.actions.get(segmentOf(call.operation))?.input;
  if (asked !== undefined && (asked.isRequired || input.isGiven)) {
    call.arguments = input.read();
  }
  await actOn(adapter, call);
  return answerOf(call.output);
};

const answerOf = (output: Json | undefined): Outcome => (output === undefined ? {} : { answer: output });

const withExpected = <Input, Output>(
  call: Call<Input, Output>,
  expected: Tags | undefined,
): Call<Input, Output> => {
  if (expected !== undefined) {
    call.expected = expected;
  }
  return call;
};
