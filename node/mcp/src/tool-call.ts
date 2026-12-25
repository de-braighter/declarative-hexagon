import {
  EVERYBODY,
  isObject,
  type Json,
  type JsonObject,
  memberOf,
  membersOf,
  Operations,
} from "@de-braighter/hexagon-core";
import { HttpStatus, type Person, Problem, type PropertyError } from "@de-braighter/hexagon-flow";
import { type Calls, type DoorOutcome, isAllowed } from "@de-braighter/hexagon-rest";
import type { Tool } from "./tool.ts";
import { Argument } from "./tool-schema.ts";

/** The answer of the application to a call of the tool, or the Problem it throws where it says no, as in Java's Tool. */
export const outcomeOfTool = (
  tool: Tool,
  calls: Calls,
  given: JsonObject,
  person: Person | undefined,
): Promise<DoorOutcome> => {
  const { offer } = tool;
  if (offer.operation.name === Operations.list.name) {
    return calls.call(offer, { input: given }, person);
  }
  // Whoever may not do it hears that first, and nothing about their arguments.
  if (isOffered(tool, person)) {
    checkArguments(tool, given);
  }
  const id = memberOf(given, Argument.id);
  const values = memberOf(given, Argument.values);
  const version = memberOf(given, Argument.version);
  return calls.call(
    offer,
    {
      ...(typeof id === "string" ? { id } : {}),
      ...(isObject(values) ? { input: values } : {}),
      ...(typeof version === "string" ? { version } : {}),
    },
    person,
  );
};

/** Whether the person may do what the tool does, so that the list offers it. */
export const isOffered = (tool: Tool, person: Person | undefined): boolean =>
  isAllowed(tool.offer.resource.accesses.get(tool.offer.operation.name) ?? EVERYBODY, person);

const checkArguments = (tool: Tool, given: JsonObject): void => {
  const schema = memberOf(tool.shown, "inputSchema");
  const known = memberOf(schema, "properties");
  const errors: PropertyError[] = membersOf(given)
    .filter(([name]) => memberOf(known, name) === undefined)
    .map(([name]) => ({ property: name, message: misplacedOf(known, name) }));
  errors.push(...textErrorsOf(known, given));
  const values = memberOf(given, Argument.values);
  const isRequired = JSON.stringify(memberOf(schema, "required") ?? null).includes(`"${Argument.values}"`);
  if (
    memberOf(known, Argument.values) !== undefined &&
    (values === undefined ? isRequired : !isObject(values))
  ) {
    errors.push({
      property: Argument.values,
      message: "must be an object with the properties of the contract",
    });
  }
  if (errors.length > 0) {
    const detail = errors.map((error) => `'${error.property}' ${error.message}`).join("; ");
    throw new Problem(HttpStatus.badRequest, detail, errors);
  }
};

const misplacedOf = (known: Json | undefined, name: string): string =>
  memberOf(memberOf(memberOf(known, Argument.values), "properties"), name) === undefined
    ? "is no argument of this tool"
    : `belongs into '${Argument.values}'`;

/** The id and the version have to be texts that are not empty, where the tool takes them. */
const textErrorsOf = (known: Json | undefined, given: JsonObject): readonly PropertyError[] => {
  const isWrong = (name: Argument): boolean =>
    memberOf(known, name) !== undefined && !isText(memberOf(given, name));
  return [Argument.id, Argument.version].filter(isWrong).map(textErrorOf);
};

const isText = (value: Json | undefined): boolean => typeof value === "string" && value !== "";

const textErrorOf = (name: Argument): PropertyError => ({
  property: name,
  message:
    name === Argument.version
      ? "is missing: read the item first, and give the version that it answers"
      : "must be a text that is not empty",
});
