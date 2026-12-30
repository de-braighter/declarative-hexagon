/** What happens in a running application, as whoever runs it may hear it. */
export const EventKind = { call: "call", sent: "sent", received: "received" } as const;
export type EventKind = (typeof EventKind)[keyof typeof EventKind];

/** What became of a message at one receiver. */
export const Reception = {
  done: "done",
  /** It comes again after a pause. */
  again: "again",
  /** It was set aside, for a person to look at. */
  setAside: "set aside",
  /** It cannot be handled, and nobody keeps it. */
  lost: "lost",
} as const;
export type Reception = (typeof Reception)[keyof typeof Reception];

/** A request that was answered. */
export interface CallEvent {
  readonly event: typeof EventKind.call;
  /** The id of the call, which everything that it caused names too. */
  readonly callId: string;
  readonly method: string;
  /** The path as the contract writes it, such as /loans/{id}, or as it was called where the contract has none. */
  readonly path: string;
  /** What an agent has called by its door, such as POST /loans. */
  readonly operation?: string;
  /** Of the answer. For an agent that has called an operation, it is the status of that one. */
  readonly status: number;
  readonly milliseconds: number;
}

/** A message that was stored with its change, or handed over where the items live in memory. */
export interface SentEvent {
  readonly event: typeof EventKind.sent;
  readonly callId?: string;
  /** The id of the message, by which its receivers name it too, also those of another application. */
  readonly messageId: string;
  readonly channel: string;
  /** The part that has sent it, "" for the application itself. */
  readonly part: string;
}

/** A message that one receiver has had, which is a call of its own. */
export interface ReceivedEvent {
  readonly event: typeof EventKind.received;
  readonly callId: string;
  readonly messageId: string;
  readonly channel: string;
  readonly part: string;
  /** What it was to do, such as /loans return. */
  readonly receiver: string;
  readonly reception: Reception;
  readonly milliseconds: number;
}

/** Nothing of a request, a message or an item stands in it, and no person. */
export type ApplicationEvent = CallEvent | SentEvent | ReceivedEvent;

export type Hears = (event: ApplicationEvent) => void;
