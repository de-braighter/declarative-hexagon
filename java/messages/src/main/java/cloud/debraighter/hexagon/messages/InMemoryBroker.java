package cloud.debraighter.hexagon.messages;

import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/** A broker inside the process, for examples and tests. It delivers at once, to receivers in the same process only, and remembers everything. */
public final class InMemoryBroker implements Broker {
  private final Map<String, List<Consumer<ObjectNode>>> handlers = new ConcurrentHashMap<>();
  private final Map<String, List<ObjectNode>> published = new ConcurrentHashMap<>();
  private final List<String> failures = new CopyOnWriteArrayList<>();

  @Override
  public void publish(String channel, ObjectNode payload) {
    published.computeIfAbsent(channel, key -> new CopyOnWriteArrayList<>()).add(payload.deepCopy());
    // A receiver that fails must not fail the sender, whose change is stored by now, nor the other receivers.
    for (Consumer<ObjectNode> handler : handlers.getOrDefault(channel, List.of())) {
      try {
        handler.accept(payload.deepCopy());
      } catch (RuntimeException e) {
        failures.add(channel + ": " + e.getMessage());
      }
    }
  }

  @Override
  public void subscribe(String channel, Consumer<ObjectNode> handler) {
    handlers.computeIfAbsent(channel, key -> new CopyOnWriteArrayList<>()).add(handler);
  }

  /** What receivers could not handle, oldest first. A real broker would retry or park such a message. */
  public List<String> failures() {
    return List.copyOf(failures);
  }

  /** Everything that was published on a channel, oldest first. */
  public List<ObjectNode> published(String channel) {
    return List.copyOf(published.getOrDefault(channel, List.of()));
  }
}
