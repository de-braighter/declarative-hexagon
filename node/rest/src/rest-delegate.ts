import {
  type Action,
  type Input,
  isObject,
  type Json,
  type JsonObject,
  managedOutputsOf,
  memberOf,
  type Resource,
  segmentOf,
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
import { boundMistakesOf, boundsByPropertyOf } from "./exact-bounds.ts";
import { Judged } from "./mistake.ts";
import { checkNumbers } from "./numbers.ts";
import { parametersOf } from "./parameters.ts";
import { parameterSchemaOf, requestSchemaOf } from "./request-schema.ts";
import { checkOf } from "./schema-check.ts";

/** The driving adapter of a resource, speaking REST: it checks each call against the contract and hands it on. */
export const restDelegateOf = (resource: Resource, useCase: Part): Part => {
  const itemOf = itemReaderOf(resource);
  const checkCondition = conditionCheckOf(resource);
  const declaredParameters = declaredParametersOf(resource);
  const parameterBounds = boundsByPropertyOf(declaredParameters);
  const checkParameters = checkOf(
    parameterSchemaOf(resource.parameters, memberOf(resource.schema, "components")),
    Judged.parameters,
    (parameters) => (isObject(parameters) ? boundMistakesOf(parameters, parameterBounds) : []),
  );
  const checkInput = inputCheckOf(resource);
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
    act: (call: IdCall) => {
      checkInput(call);
      checkCondition(call);
      return actOn(useCase, call);
    },
  };
};

/** The item of a body, once the contract accepts it. Clients may send back what they received, but read-only values are not theirs to set. */
const itemReaderOf = (resource: Resource): ((body: JsonObject) => JsonObject) => {
  const checkItem = bodyCheckOf(resource.schema, resource.properties, managedOutputsOf(resource));
  const readOnlyNames = [...resource.properties]
    .filter(([, schema]) => memberOf(schema, "readOnly") === true)
    .map(([name]) => name);
  return (body) => {
    checkItem(body);
    return readOnlyNames.reduce(withoutMember, body);
  };
};

/** The check of a body against a schema of the contract as it applies to requests, its numbers first. */
const bodyCheckOf = (
  schema: JsonObject,
  properties: ReadonlyMap<string, Json>,
  managed: ReadonlySet<string> = new Set(),
): ((body: JsonObject) => void) => {
  const boundsByProperty = boundsByPropertyOf(properties);
  const check = checkOf(requestSchemaOf(schema, properties, managed), Judged.body, (body) =>
    isObject(body) ? boundMistakesOf(body, boundsByProperty) : [],
  );
  return (body) => {
    checkNumbers(body, properties, Judged.body);
    check(body);
  };
};

/** What an action takes, once the contract accepts it: each action checks its input as a body. */
const inputCheckOf = (resource: Resource): ((call: IdCall) => void) => {
  const checksByAction = new Map(
    [...resource.actions]
      .filter((entry): entry is [string, Action & { input: Input }] => entry[1].input !== undefined)
      .map(([name, action]) => [name, bodyCheckOf(action.input.schema, action.input.properties)]),
  );
  return (call) => {
    const check = checksByAction.get(segmentOf(call.operation));
    if (check !== undefined && call.arguments !== undefined) {
      check(call.arguments);
    }
  };
};

/** The action of the use cases; a resource whose use cases carry out no action has none in its contract. */
export const actOn = (useCase: Part, call: IdCall): Promise<void> => {
  if (useCase.act === undefined) {
    throw new Problem(HttpStatus.notImplemented, "The Node.js build does not carry out actions here");
  }
  return useCase.act(call);
};

/** Without the header If-Match, the caller could overwrite a change without having seen it. */
const conditionCheckOf =
  (resource: Resource) =>
  (call: ItemCall | IdCall): void => {
    if (call.expected === undefined && resource.versioning.expected) {
      throw new Problem(
        HttpStatus.preconditionRequired,
        "Read the item first, and send its ETag in the header If-Match",
      );
    }
  };

/** The declared schema of each parameter that has one, so that a whole decimal can become the integer it declares. */
const declaredParametersOf = (resource: Resource): ReadonlyMap<string, Json> =>
  new Map(
    [...resource.parameters]
      .map(([name, parameter]) => [name, memberOf(parameter, "schema")] as const)
      .filter((entry): entry is readonly [string, JsonObject] => isObject(entry[1])),
  );
