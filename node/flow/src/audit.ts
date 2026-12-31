import type { Person } from "./person.ts";

/** What became of an item. An action, such as accept, is an update. */
export const ChangeKind = { create: "create", update: "update", delete: "delete" } as const;
export type ChangeKind = (typeof ChangeKind)[keyof typeof ChangeKind];

/** Who changed what, for those who have to answer for it later. No value of the item stands in it. */
export interface AuditEntry {
  /** Its own id, so that a copy is not taken twice. */
  readonly id: string;
  /** When it happened, in UTC. */
  readonly at: string;
  readonly kind: ChangeKind;
  /** The part whose item it is, "" for the application itself. */
  readonly part: string;
  /** The path of the resource inside of its part, such as /loans. */
  readonly resource: string;
  readonly itemId: string;
  /** The names of the properties that hold something else now, or all that a new item has. None for a deleted one. */
  readonly properties: readonly string[];
  /** Absent where nobody is signed in, and where a message has caused the change. */
  readonly person?: Pick<Person, "id" | "name">;
  /** The call that caused the change, as the log names it. */
  readonly callId?: string;
  /** What was called, such as POST /loans/{id}/accept, or the receiver of the message. */
  readonly operation?: string;
}

/** The driven port that keeps the audit. */
export interface Audit {
  /** Runs a change together with the entries that it keeps. Where they lie beside the items, both are stored or neither. */
  transact<Answer>(work: () => Promise<Answer>): Promise<Answer>;
  keep(entry: AuditEntry): Promise<void>;
}
