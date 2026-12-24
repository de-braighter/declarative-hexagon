package cloud.debraighter.hexagon.examples;

import cloud.debraighter.hexagon.messages.InMemoryBroker;
import com.fasterxml.jackson.core.JsonGenerator;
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
  private static final ObjectMapper JSON = new ObjectMapper()
      .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
      .enable(JsonGenerator.Feature.WRITE_BIGDECIMAL_AS_PLAIN);
  private static final long SECONDS_TO_HANDLE = 10;
  /** The words with which every failure of this bridge begins, so that no case takes one for a failure of a build. */
  static final String BRIDGE = "The bridge to the Node.js build: ";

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
    JsonNode named = JSON.readTree(line);
    if (!named.has("subscribe")) throw new IOException(BRIDGE + "a line before the address is no subscription: " + line);
    String channel = named.path("subscribe").asText();
    int subscription = subscriptions++;
    broker.subscribe(channel, payload -> deliver(subscription, payload));
  }

  /**
   * A line that the process wrote while it listened. A publish is passed on aside, so that this reader goes on. A line
   * that is no answer and no publish is named on the errors and skipped, so that one stray line stops nothing.
   */
  void read(String line) {
    JsonNode message;
    try {
      message = JSON.readTree(line);
    } catch (IOException notJson) {
      message = JSON.nullNode();
    }
    if (message.has("delivered")) {
      CompletableFuture<JsonNode> waiting = deliveries.remove(message.path("delivered").asLong());
      if (waiting != null) waiting.complete(message);
    } else if (message.has("publish")) {
      JsonNode publish = message;
      Thread.ofVirtual().start(() -> publish(publish));
    } else {
      // A subscription after the address would come too late for a message published meanwhile.
      System.err.println(BRIDGE + "a line that is no answer and no publish: " + line);
    }
  }

  /** The process has stopped writing: every delivery that waits fails now, with the cause, instead of in time. */
  void end(Throwable cause) {
    IllegalStateException ended = new IllegalStateException(BRIDGE + "the process stopped writing", cause);
    deliveries.values().forEach(waiting -> waiting.completeExceptionally(ended));
    deliveries.clear();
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
    JsonNode handled;
    try {
      write(line.set("payload", payload));
      handled = handledOf(answer);
    } finally {
      deliveries.remove(number);
    }
    if (!handled.path("failure").isNull()) throw new IllegalStateException(handled.path("failure").asText());
  }

  private static JsonNode handledOf(CompletableFuture<JsonNode> answer) {
    try {
      return answer.get(SECONDS_TO_HANDLE, TimeUnit.SECONDS);
    } catch (InterruptedException interrupted) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException(BRIDGE + "interrupted while the process handled a message", interrupted);
    } catch (ExecutionException | TimeoutException failure) {
      throw new IllegalStateException(BRIDGE + "the process did not handle a message in time", failure);
    }
  }

  private synchronized void write(JsonNode line) {
    try {
      input.write((JSON.writeValueAsString(line) + "\n").getBytes(StandardCharsets.UTF_8));
      input.flush();
    } catch (IOException failure) {
      throw new UncheckedIOException(BRIDGE + "the process takes no more lines", failure);
    }
  }
}
