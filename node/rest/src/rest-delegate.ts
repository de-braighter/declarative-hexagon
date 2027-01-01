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
  togethersOf,
} from "@de-braighter/hexagon-core";
import {
  type ActRequest,
  type ActTogetherRequest,
  actOn,
  actTogetherOn,
  type ConditionalRequest,
  givenToEach,
  HttpStatus,
  Problem,
  type UseCases,
  withExactMember,
  withoutMember,
} from "@de-braighter/hexagon-flow";
import { boundMistakesOf, boundsByPropertyOf } from "./exact-bounds.ts";
import { Judged } from "./mistake.ts";
import { checkNumbers } from "./numbers.ts";
import { parametersOf } from "./parameters.ts";
import { parameterSchemaOf, requestSchemaOf } from "./request-schema.ts";
import { checkOf } from "./schema-check.ts";

/**
 * The use cases of a resource as HTTP and the doors ask them: each request is checked against the contract first, and
 * what clients may not set is left out.
 */
export const restDelegateOf = (resource: Resource, useCases: UseCases): UseCases => {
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
  const checkBodyOfAll = togetherCheckOf(resource);
  // Each is asynchronous, so that a refusal always is an answer of the promise.
  return {
    list: async (request) =>
      useCases.list({
        ...request,
        parameters: parametersOf(resource, request.parameters, checkParameters, declaredParameters),
      }),
    create: async (request) => useCases.create({ ...request, item: itemOf(request.item) }),
    read: async (request) => useCases.read(request),
    update: async (request) => {
      // The id comes from the path, so it survives although clients may not set it.
      const id = textAt(request.item, "id");
      const item = withExactMember(itemOf(request.item), "id", id);
      checkCondition(request);
      return useCases.update({ ...request, item });
    },
    delete: async (request) => {
      checkCondition(request);
      return useCases.delete(request);
    },
    act: async (request) => {
      checkInput(request);
      checkCondition(request);
      return actOn(useCases, request);
    },
    actTogether: async (request) => {
      checkBodyOfAll(request);
      return actTogetherOn(useCases, request);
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
const inputCheckOf = (resource: Resource): ((request: ActRequest) => void) => {
  const checksByAction = new Map(
    [...resource.actions]
      .filter((entry): entry is [string, Action & { input: Input }] => entry[1].input !== undefined)
      .map(([name, action]) => [name, bodyCheckOf(action.input.schema, action.input.properties)]),
  );
  return ({ operation, input }) => {
    const check = checksByAction.get(segmentOf(operation));
    if (check !== undefined && input !== undefined) {
      check(input);
    }
  };
};

/** The body of an action with several items, and what each of them gets from it, as if it came alone. */
const togetherCheckOf = (resource: Resource): ((request: ActTogetherRequest) => void) => {
  const checkOne = inputCheckOf(resource);
  const checksByAction = new Map(
    togethersOf(resource).map(({ operation, input }) => [
      segmentOf(operation),
      bodyCheckOf(input.schema, input.properties),
    ]),
  );
  return ({ operation, input }) => {
    const name = segmentOf(operation);
    checksByAction.get(name)?.(input);
    checkOne({ operation, id: "", input: givenToEach(resource, name, input) });
  };
};

/** Without the header If-Match, the caller could overwrite a change without having seen it. */
const conditionCheckOf =
  (resource: Resource) =>
  ({ expected }: ConditionalRequest): void => {
    if (expected === undefined && resource.versioning.expected) {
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
