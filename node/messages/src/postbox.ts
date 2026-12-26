import type { Delivery, Message, Outcome } from "./broker.ts";

/**
 * Where a part of an application keeps its messages, beside its items. What is stored inside one `transact`, items
 * and messages, is stored completely or not at all.
 */
export interface Postbox {
  /** Runs the work in one transaction, or in the one that is already under way. */
  transact<Answer>(work: () => Promise<Answer>): Promise<Answer>;
  /** Does the work once the transaction under way is stored, and never if it is not. */
  afterCommit(work: () => void): void;
  /** Whether a transaction is under way for whoever asks. */
  isInTransaction(): boolean;
  /** Keeps a message that has to be sent. */
  keep(message: Message): Promise<void>;
  /**
   * Hands the next message that is due to `send`, outside of any transaction, and forgets it once it is done. The
   * messages of one channel keep their order, so one that has to come again holds back those behind it.
   * @returns the message, or undefined where none is due or another instance sends just now
   */
  sendNext(send: (delivery: Delivery) => Promise<Outcome>): Promise<Message | undefined>;
  /** Notes that a receiver handles a message. Answers false if it has done so before. */
  note(receiver: string, message: Message): Promise<boolean>;
  /** Keeps a message that a receiver cannot handle, with the reason, for a person to look at. */
  setAside(receiver: string, message: Message, reason: string): Promise<void>;
  /** Forgets the notes that are too old for the message to come again. */
  forgetOldNotes(): Promise<void>;
}
