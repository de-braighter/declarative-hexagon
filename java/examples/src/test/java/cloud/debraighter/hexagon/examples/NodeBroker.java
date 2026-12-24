package cloud.debraighter.hexagon.examples;

import cloud.debraighter.hexagon.messages.InMemoryBroker;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Joins the Node.js build, started with {@code --broker stdio}, to a test's broker, one JSON object per line. Each
 * subscription of the process becomes a receiver of the test's broker, which waits until the process has handled the
 * message, and each message the process publishes goes to the test's broker before the process hears that it went.
 * So the broker sees the Node.js build as it sees the Java build in its own process. The words are those of
 * {@code node/messages/src/stdio-lines.ts}.
 */
final class NodeBroker {
  private static final ObjectMapper JSON = new ObjectMapper().enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS);
  private static final long SECONDS_TO_HANDLE = 10;

  private final InMemoryBroker broker;
  private final OutputStream input;
  private final Map<Long, CompletableFuture<JsonNode>> deliveries = new ConcurrentHashMap<>();
  private final AtomicLong delivered = new AtomicLong();
  private int subscriptions;

  NodeBroker(InMemoryBroker broker, OutputStream input) {
    this.broker = broker;
    this.input = input;
  }

  /** A line that the process wrote before it listened. */
  void subscribe(String line) throws IOException {
    String channel = JSON.readTree(line).path("subscribe").asText();
    int subscription = subscriptions++;
    broker.subscribe(channel, payload -> deliver(subscription, payload));
  }

  /** A line that the process wrote while it listened. A publish is passed on aside, so that this reader goes on. */
  void read(String line) throws IOException {
    JsonNode message = JSON.readTree(line);
    if (message.has("delivered")) {
      CompletableFuture<JsonNode> waiting = deliveries.remove(message.path("delivered").asLong());
      if (waiting != null) waiting.complete(message);
    } else if (message.has("publish")) {
      Thread.ofVirtual().start(() -> publish(message));
    }
  }

  private void publish(JsonNode message) {
    broker.publish(message.path("publish").asText(), (ObjectNode) message.path("payload"));
    write(JSON.createObjectNode().set("published", message.path("number")));
  }

  /** Waits until the process has handled the message; a problem it met fails this receiver, as it would in Java. */
  private void deliver(int subscription, ObjectNode payload) {
    long number = delivered.incrementAndGet();
    CompletableFuture<JsonNode> answer = new CompletableFuture<>();
    deliveries.put(number, answer);
    ObjectNode line = JSON.createObjectNode().put("deliver", number).put("subscription", subscription);
    write(line.set("payload", payload));
    JsonNode handled = handledOf(answer);
    if (!handled.path("failure").isNull()) throw new IllegalStateException(handled.path("failure").asText());
  }

  private static JsonNode handledOf(CompletableFuture<JsonNode> answer) {
    try {
      return answer.get(SECONDS_TO_HANDLE, TimeUnit.SECONDS);
    } catch (InterruptedException interrupted) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException("Interrupted while the Node.js build handled a message", interrupted);
    } catch (ExecutionException | TimeoutException failure) {
      throw new IllegalStateException("The Node.js build did not handle a message in time", failure);
    }
  }

  private synchronized void write(JsonNode line) {
    try {
      input.write((JSON.writeValueAsString(line) + "\n").getBytes(StandardCharsets.UTF_8));
      input.flush();
    } catch (IOException failure) {
      throw new UncheckedIOException(failure);
    }
  }
}
