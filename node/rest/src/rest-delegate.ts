import {
  isObject,
  type Json,
  type JsonObject,
  memberOf,
  type Resource,
  textAt,
} from "@de-braighter/hexagon-core";
import {
  HttpStatus,
  type IdCall,
  type ItemCall,
  type ListCall,
  type Part,
  Problem,
  withExactMember,
  withoutMember,
} from "@de-braighter/hexagon-flow";
import { checkNumbers } from "./numbers.ts";
import { parametersOf } from "./parameters.ts";
import { parameterSchemaOf, requestSchemaOf } from "./request-schema.ts";
import { checkOf } from "./schema-check.ts";

/** The driving adapter of a resource, speaking REST: it checks each call against the contract and hands it on. */
export const restDelegateOf = (resource: Resource, useCase: Part): Part => {
  const checkItem = checkOf(requestSchemaOf(resource.schema, resource.properties, new Set()));
  const checkParameters = checkOf(
    parameterSchemaOf(resource.parameters, memberOf(resource.schema, "components")),
  );
  const declaredParameters = declaredParametersOf(resource);
  /** Clients may send back what they received, but read-only values are not theirs to set. */
  const itemOf = (body: JsonObject): JsonObject => {
    checkNumbers(body, resource.properties);
    checkItem(body);
    let item = body;
    for (const [name, schema] of resource.properties) {
      if (memberOf(schema, "readOnly") === true) {
        item = withoutMember(item, name);
      }
    }
    return item;
  };
  /** Without the header, the caller could overwrite a change without having seen it. */
  const checkCondition = (call: ItemCall | IdCall): void => {
    if (call.expected === undefined && resource.versioning.expected) {
      throw new Problem(
        HttpStatus.preconditionRequired,
        "Read the item first, and send its ETag in the header If-Match",
      );
    }
  };
  return {
    list: (call: ListCall) => {
      call.input = {
        parameters: parametersOf(resource, call.input.parameters, checkParameters, declaredParameters),
      };
      return useCase.list(call);
    },
    create: (call: ItemCall) => {
      call.input = itemOf(call.input);
      return useCase.create(call);
    },
    read: (call: IdCall) => useCase.read(call),
    update: (call: ItemCall) => {
      // The id comes from the path, so it survives although clients may not set it.
      const id = textAt(call.input, "id");
      call.input = withExactMember(itemOf(call.input), "id", id);
      checkCondition(call);
      return useCase.update(call);
    },
    delete: (call: IdCall) => {
      checkCondition(call);
      return useCase.delete(call);
    },
  };
};

/** The declared schema of each parameter that has one, so that a whole decimal can become the integer it declares. */
const declaredParametersOf = (resource: Resource): ReadonlyMap<string, Json> =>
  new Map(
    [...resource.parameters]
      .map(([name, parameter]) => [name, memberOf(parameter, "schema")] as const)
      .filter((entry): entry is readonly [string, JsonObject] => isObject(entry[1])),
  );
