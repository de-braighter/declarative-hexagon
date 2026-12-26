package cloud.debraighter.hexagon.messages;

import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

/** What the message delegates need from a message broker, whatever the product. */
public interface Broker {
  /**
   * Whether a publish on the channel returns only once every receiver has had the message, as in a broker inside the
   * process. Then a sender may wait for it, so that its caller sees what the message has done.
   */
  boolean isInProcess(String channel);

  /** Returns once the broker keeps the message, or once every receiver has had it. */
  Outcome publish(Delivery delivery);

  void subscribe(Subscription subscription);

  /** Hears of a channel that the application sends on, so that a broker outside can miss it at the start. */
  default void sendsOn(String channel) {}

  /** Hears of the channels that the application hides, whose messages must not leave the process. */
  default void hide(Set<String> channels) {}

  /** Begins to deliver, once every receiver has subscribed and its data is ready. */
  default void start() {}

  /** Delivers no other message and returns once those under way are handled. A publish still works afterwards. */
  default void stop() {}

  /** Publishes a payload as a message of its own, for code that is written by hand. */
  default void publish(String channel, ObjectNode payload) {
    publish(new Delivery(new Message(UUID.randomUUID().toString(), channel, payload), 1));
  }

  /** Hears every payload of a channel, for code that is written by hand. */
  default void subscribe(String channel, Consumer<ObjectNode> handler) {
    subscribe(new Subscription(channel, channel, delivery -> {
      handler.accept(delivery.message().payload());
      return Outcome.DONE;
    }));
  }
}
