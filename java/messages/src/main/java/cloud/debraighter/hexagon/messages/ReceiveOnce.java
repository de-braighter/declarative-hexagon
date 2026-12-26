package cloud.debraighter.hexagon.messages;

import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * A receiver that lets every message have its effect once: it notes the message in the transaction of its change. A
 * message that it cannot handle comes again after a growing pause, and is set aside after the last try. One that
 * breaks its channel is set aside at once, since it stays as it is.
 *
 * @param receiver its name among those of its part, such as {@code /loans create}
 * @param check refuses a payload that breaks the channel
 * @param call what the message stands for
 */
record ReceiveOnce(String receiver, Consumer<ObjectNode> check, Consumer<ObjectNode> call, Post post)
    implements Function<Delivery, Outcome> {
  @Override
  public Outcome apply(Delivery delivery) {
    Message message = delivery.message();
    try {
      check.accept(message.payload());
    } catch (RuntimeException broken) {
      return setAsideOrAgain(delivery, broken);
    }
    try {
      post.postbox().transact(() -> {
        if (post.postbox().note(receiver, message)) call.accept(message.payload());
      });
      return Outcome.DONE;
    } catch (RuntimeException problem) {
      return delivery.attempt() < Retries.MOST_ATTEMPTS ? again(delivery) : setAsideOrAgain(delivery, problem);
    }
  }

  /** Without its database it cannot set anything aside either, so the message has to come again. */
  private Outcome setAsideOrAgain(Delivery delivery, RuntimeException problem) {
    Message message = delivery.message();
    try {
      post.postbox().transact(() -> {
        if (post.postbox().note(receiver, message)) post.postbox().setAside(receiver, message, String.valueOf(problem.getMessage()));
      });
    } catch (RuntimeException e) {
      return again(delivery);
    }
    post.say(receiver + ": message " + message.id() + " on " + message.channel() + " was set aside, since it cannot be handled");
    return Outcome.DONE;
  }

  private Outcome again(Delivery delivery) {
    Message message = delivery.message();
    post.say(receiver + ": message " + message.id() + " on " + message.channel() + " cannot be handled yet and comes again");
    return new Outcome(Retries.pauseAfter(delivery.attempt()));
  }
}
