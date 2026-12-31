import { callOf } from "@de-braighter/hexagon-core";
import { type Gate, HttpStatus, type Offer, Problem } from "@de-braighter/hexagon-flow";
import type { Endpoint } from "@de-braighter/hexagon-rest";
import { asCall, type CallUnderWay, callUnderWay } from "./calls-under-way.ts";
import { EventKind, type Hears } from "./events.ts";

/** A page loads dozens of files, which say nothing about the application. */
const FILES_OF_THE_PAGE = /^\/ui(\/|$)/;
/** A path that no contract has is as long as its caller likes. */
const LONGEST_PATH = 200;

/** The gate, which notes at the call under way what it has found and reached. */
export const notingGateOf = (gate: Gate): Gate => ({
  ...gate,
  offersAt: (path) => {
    const found = gate.offersAt(path);
    const call = callUnderWay();
    const [first] = found.offers;
    if (call !== undefined && first !== undefined) {
      call.path = contractPathOf(first);
    }
    return found;
  },
  call: async (offer, input, person) => {
    const under = callUnderWay();
    if (under !== undefined) {
      under.operation = callOf(offer.path, offer.operation);
    }
    const note = (status: number): void => {
      const call = callUnderWay();
      if (call !== undefined) {
        call.reached = { offer, status };
      }
    };
    try {
      const outcome = await gate.call(offer, input, person);
      note(offer.operation.status);
      return outcome;
    } catch (error) {
      note(error instanceof Problem ? error.status : HttpStatus.internalServerError);
      throw error;
    }
  },
});

/** The path that names no item, unlike the one that is called. All offers of one address share it. */
const contractPathOf = (offer: Offer): string => {
  const call = callOf(offer.path, offer.operation);
  return call.slice(call.indexOf(" ") + 1);
};

/** The endpoint, which tells of each request once it is answered. @param doorPaths where agents and others come in */
export const heardEndpointOf =
  (endpoint: Endpoint, doorPaths: ReadonlySet<string>, hears: Hears): Endpoint =>
  (request) =>
    asCall(async (call) => {
      const begin = performance.now();
      const answer = await endpoint(request);
      const isFile = FILES_OF_THE_PAGE.test(request.path) && answer.status < HttpStatus.badRequest;
      if (!isFile) {
        hears({
          event: EventKind.call,
          callId: call.id,
          method: request.method,
          ...placeOf(request.path, call, doorPaths),
          status: doorPaths.has(request.path) ? (call.reached?.status ?? answer.status) : answer.status,
          milliseconds: Math.round(performance.now() - begin),
        });
      }
      return answer;
    });

const placeOf = (
  called: string,
  { path, reached }: CallUnderWay,
  doorPaths: ReadonlySet<string>,
): { readonly path: string; readonly operation?: string } => ({
  path: path ?? called.slice(0, LONGEST_PATH),
  ...(reached === undefined || !doorPaths.has(called)
    ? {}
    : { operation: callOf(reached.offer.path, reached.offer.operation) }),
});
