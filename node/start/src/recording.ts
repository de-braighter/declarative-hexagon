import {
  accessOfCall,
  callOf,
  callsOfResource,
  isList,
  isObject,
  type Json,
  type JsonObject,
  type Resource,
  textOfJson,
} from "@de-braighter/hexagon-core";
import {
  type CallInput,
  type Gate,
  HttpStatus,
  type Offer,
  type Outcome,
  type Person,
  Problem,
} from "@de-braighter/hexagon-flow";
import type { KeepRecording } from "@de-braighter/hexagon-sql";
import { type CallUnderWay, callUnderWay } from "./calls-under-way.ts";
import { copyOf } from "./found-items.ts";
import { withoutSecrets } from "./secrets.ts";

/** A longer recording keeps only what the log has of the call, too. */
const LONGEST_TEXT = 262_144;

/** What the calls of an application give a recording: who called, and with what. */
interface Asked {
  readonly at: string;
  readonly offer: Offer;
  readonly input: CallInput;
  readonly person: Person | undefined;
  /** What the caller has sent, once somebody has read it. */
  given?: JsonObject;
}

/** What a call ended with. */
interface Ended {
  readonly status: number;
  readonly members: JsonObject;
}

/**
 * The gate, which hands on each call with all that it held: what the caller has sent, the items as the call has found
 * them, and the answer. So somebody can play the same call again elsewhere.
 */
export const recordingGateOf = (
  gate: Gate,
  keep: (recording: Parameters<KeepRecording>[0]) => void,
): Gate => {
  const roles = rolesOf(gate.offers);
  const record = (asked: Asked, ended: Ended): void => {
    const call = callUnderWay();
    if (call !== undefined) {
      const isFailed = ended.status >= HttpStatus.badRequest;
      keep({ callId: call.id, isFailed, text: textOf(call, asked, ended, roles) });
    }
  };
  return {
    ...gate,
    call: async (offer, input, person) => {
      const asked: Asked = { at: new Date().toISOString(), offer, input, person };
      const read = (): JsonObject => {
        const given = input.read();
        // Copied, since handwritten code may change what it gets.
        asked.given = withoutSecrets(offer.resource, copyOf(given));
        return given;
      };
      try {
        const outcome = await gate.call(offer, { ...input, read }, person);
        record(asked, endOf(offer, outcome));
        return outcome;
      } catch (error) {
        record(asked, failureOf(error));
        throw error;
      }
    },
  };
};

const textOf = (
  call: CallUnderWay,
  { at, offer, input, person, given }: Asked,
  { status, members }: Ended,
  roles: readonly string[],
): string => {
  const [operation, tags] = [callOf(offer.path, offer.operation), expectedOf(input)];
  const short = { callId: call.id, at, operation, status };
  const whole = textOfJson({
    ...short,
    ...(input.id === undefined ? {} : { id: input.id }),
    ...(given === undefined ? {} : { input: given }),
    ...(tags === undefined ? {} : { expected: tags }),
    ...(person === undefined ? {} : { person: personOf(person, roles) }),
    ...members,
    found: call.found.all().map((found) => ({ ...found })),
  });
  return whole.length > LONGEST_TEXT ? textOfJson({ ...short, isCut: true }) : whole;
};

/** The revisions that the caller accepts, or * for any. A header of another form is the caller's mistake, and names none. */
const expectedOf = (input: CallInput): Json | undefined => {
  try {
    const tags = input.expectedTags();
    return tags?.isAny === true ? "*" : tags?.revisions;
  } catch {
    return undefined;
  }
};

const personOf = ({ id, name, has }: Person, roles: readonly string[]): JsonObject => ({
  id,
  name,
  roles: roles.filter((role) => has(role)),
});

const endOf = ({ operation, resource }: Offer, { answer }: Outcome): Ended => ({
  status: operation.status,
  members: answer === undefined ? {} : { answer: withoutSecretsIn(resource, answer) },
});

const failureOf = (error: unknown): Ended =>
  error instanceof Problem
    ? {
        status: error.status,
        members: { problem: { detail: error.message, errors: error.errors.map((one) => ({ ...one })) } },
      }
    : { status: HttpStatus.internalServerError, members: { problem: { detail: String(error), errors: [] } } };

/** Every role that the contracts and the weave files name. A person only answers whether they have one. */
const rolesOf = (offers: readonly Offer[]): readonly string[] =>
  [
    ...new Set(
      offers.flatMap(({ resource }) => [
        ...callsOfResource(resource).flatMap((call) => accessOfCall(resource, call).alternatives.flat()),
        ...(resource.own?.all.roles ?? []),
        ...[...resource.seen.values()].flatMap(({ roles }) => roles),
      ]),
    ),
  ].sort();

const withoutSecretsIn = (resource: Resource, answer: Json): Json => {
  if (isList(answer)) {
    return answer.map((item) => withoutSecretsIn(resource, item));
  }
  return isObject(answer) ? withoutSecrets(resource, answer) : answer;
};
