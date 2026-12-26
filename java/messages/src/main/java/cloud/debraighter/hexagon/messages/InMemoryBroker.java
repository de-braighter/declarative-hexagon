package cloud.debraighter.hexagon.messages;

import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/** A broker inside the process, for examples and tests. It remembers everything, see {@link ProcessBroker} for one that does not. */
public final class InMemoryBroker implements Broker {
  private final Map<String, List<ObjectNode>> published = new ConcurrentHashMap<>();
  private final List<String> failures = new CopyOnWriteArrayList<>();
  private final ProcessBroker broker = new ProcessBroker(
      (message, problem) -> failures.add(message.channel() + ": " + problem.getMessage()));

  @Override
  public boolean isInProcess(String channel) {
    return true;
  }

  @Override
  public Outcome publish(Delivery delivery) {
    Message message = delivery.message();
    published.computeIfAbsent(message.channel(), key -> new CopyOnWriteArrayList<>()).add(message.payload().deepCopy());
    return broker.publish(delivery);
  }

  @Override
  public void subscribe(Subscription subscription) {
    broker.subscribe(subscription);
  }

  /** What receivers could not handle, oldest first. */
  public List<String> failures() {
    return List.copyOf(failures);
  }

  /** Everything that was published on a channel, oldest first. */
  public List<ObjectNode> published(String channel) {
    return List.copyOf(published.getOrDefault(channel, List.of()));
  }
}
