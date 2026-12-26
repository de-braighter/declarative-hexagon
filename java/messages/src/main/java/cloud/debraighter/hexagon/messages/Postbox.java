package cloud.debraighter.hexagon.messages;

import java.util.function.Function;

/**
 * Where a part of an application keeps its messages, beside its items. What is stored inside one {@link #transact},
 * items and messages, is stored completely or not at all.
 */
public interface Postbox {
  /** Runs the work in one transaction, or in the one that is already under way in this thread. */
  void transact(Runnable work);

  /** Whether a transaction is under way in this thread. */
  boolean isInTransaction();

  /** Does the work once the transaction under way is stored, and never if it is not. */
  void afterCommit(Runnable work);

  /** Keeps a message that has to be sent. */
  void keep(Message message);

  /**
   * Hands the next message that is due to {@code send}, outside of any transaction, and forgets it once it is done.
   * The messages of one channel keep their order, so one that has to come again holds back those behind it.
   *
   * @return the message, or null where none is due or another instance sends just now
   */
  Message sendNext(Function<Delivery, Outcome> send);

  /** Notes that a receiver handles a message. Answers false if it has done so before. */
  boolean note(String receiver, Message message);

  /** Keeps a message that a receiver cannot handle, with the reason, for a person to look at. */
  void setAside(String receiver, Message message, String reason);

  /** Forgets the notes that are too old for the message to come again. */
  void forgetOldNotes();
}
