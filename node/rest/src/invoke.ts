import { type Json, type Operation, Operations, segmentOf } from "@de-braighter/hexagon-core";
import {
  type Call,
  callOf,
  HttpStatus,
  type IdCall,
  type ItemCall,
  type ListCall,
  Problem,
  type Tags,
  tagsOf,
  withExactMember,
} from "@de-braighter/hexagon-flow";
import { objectOfBody } from "./body.ts";
import { queryOf } from "./query-string.ts";
import { Header, type Request } from "./request.ts";
import type { Route } from "./route.ts";

/** What a call answers: an item or a list of items, the count of all items, and the revision for the ETag. */
export interface Outcome {
  readonly answer?: Json;
  readonly total?: number;
  readonly revision?: string;
}

/** Sends a call through the parts of the resource and gives back what it answers. */
export const invoke = async (route: Route, operation: Operation, request: Request): Promise<Outcome> => {
  const { resource, adapter } = route.served;
  const id = route.id ?? "";
  // The header is read only where the contract protects the item, as only there it means anything.
  const expectedTagsOf = (): Tags | undefined =>
    resource.versioning.expected ? tagsOf(request.headers.get(Header.ifMatch)) : undefined;
  switch (operation.name) {
    case Operations.list.name: {
      const call: ListCall = callOf(operation, { parameters: queryOf(request.query) });
      await adapter.list(call);
      const page = call.output ?? { items: [], total: 0 };
      return { answer: page.items, ...(resource.countsTotal ? { total: page.total } : {}) };
    }
    case Operations.read.name: {
      const call: IdCall = callOf(operation, id);
      await adapter.read(call);
      const revision = resource.versioning.answered ? call.revision : undefined;
      return { ...answerOf(call.output), ...(revision === undefined ? {} : { revision }) };
    }
    case Operations.create.name: {
      const call: ItemCall = callOf(operation, objectOfBody(request.body));
      await adapter.create(call);
      return answerOf(call.output);
    }
    case Operations.update.name: {
      // The answer has no ETag: RFC 9110 does not allow one here, as the application may have changed the item.
      const call: ItemCall = withExpected(
        callOf(operation, withExactMember(objectOfBody(request.body), "id", id)),
        expectedTagsOf(),
      );
      await adapter.update(call);
      return answerOf(call.output);
    }
    case Operations.delete.name: {
      const call: IdCall = withExpected(callOf(operation, id), expectedTagsOf());
      await adapter.delete(call);
      return {};
    }
    default:
      return act(route, withExpected(callOf(operation, id), expectedTagsOf()), request);
  }
};

/** Carries out an action, with what the caller gives where the contract lets it give anything. */
const act = async (route: Route, call: IdCall, request: Request): Promise<Outcome> => {
  const { resource, adapter } = route.served;
  const asked = resource.actions.get(segmentOf(call.operation))?.input;
  if (asked !== undefined && (asked.isRequired || request.body.length > 0)) {
    call.arguments = objectOfBody(request.body);
  }
  if (adapter.act === undefined) {
    throw new Problem(HttpStatus.notImplemented, "The Node.js build does not carry out actions here");
  }
  await adapter.act(call);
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
