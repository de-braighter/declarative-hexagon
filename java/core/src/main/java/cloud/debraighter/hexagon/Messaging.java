package cloud.debraighter.hexagon;

import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.Map;
import java.util.Set;

/** What the weaver needs to connect a resource to messages, whatever carries them. */
public interface Messaging {
  /** Hears first of the channels whose messages the application hides, by the addresses under which they travel. */
  default void hide(Set<String> hidden) {}

  /** Every message on a channel under receive becomes a call of the use cases. */
  void receive(Resource resource, Map<String, Channels.Channel> contract, Part useCases);

  /** Returns the step that sends the output of an operation, on the channel given for it. */
  Hook<Object, ObjectNode> send(Resource resource, Map<String, Channels.Channel> contract, Map<Operation<?, ?>, String> channels);

  /**
   * Returns the step before the use case that has the message of an operation checked before the store writes, so
   * that a message that would break its channel stores nothing. None by default: then only the send checks. The
   * use case runs the check by {@link Call#checkBeforeWrite}.
   */
  default Hook<Object, ObjectNode> check(
      Resource resource, Map<String, Channels.Channel> contract, Map<Operation<?, ?>, String> channels) {
    return call -> {};
  }

  /**
   * Returns the use cases of a resource that sends, as the driving adapters and the received messages call them, so
   * that a change and its message can be stored together. The same use cases by default.
   */
  default Part around(Resource resource, Part useCases) {
    return useCases;
  }
}
