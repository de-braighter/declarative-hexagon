package cloud.debraighter.hexagon.messages;

import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.function.Consumer;

/** What the message delegates need from a message broker, whatever the product. */
public interface Broker {
  void publish(String channel, ObjectNode payload);

  void subscribe(String channel, Consumer<ObjectNode> handler);
}
