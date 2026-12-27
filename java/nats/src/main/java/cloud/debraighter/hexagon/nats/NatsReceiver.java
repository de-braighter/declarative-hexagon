package cloud.debraighter.hexagon.nats;

import cloud.debraighter.hexagon.LongTexts;
import cloud.debraighter.hexagon.messages.Delivery;
import cloud.debraighter.hexagon.messages.Outcome;
import cloud.debraighter.hexagon.messages.Subscription;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.nats.client.Connection;
import io.nats.client.ConsumerContext;
import io.nats.client.JetStreamApiException;
import io.nats.client.Message;
import io.nats.client.api.AckPolicy;
import io.nats.client.api.ConsumerConfiguration;
import io.nats.client.api.DeliverPolicy;
import java.io.IOException;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * Gives a subscription its messages, one after another in the order of the stream. NATS hands out no other one until
 * this one is done, to no instance of the application, so that the order holds for all of them together.
 */
final class NatsReceiver {
  /** After how long without a sign of life NATS gives a message to another instance. */
  private static final Duration SILENCE = Duration.ofSeconds(30);
  private static final Duration SIGN_OF_LIFE = Duration.ofSeconds(10);
  /** How long one question for the next message stays open, which is also how long a stop may wait for it. */
  private static final Duration QUESTION = Duration.ofSeconds(2);
  /** The pause before the broker is asked again after it failed. */
  private static final Duration FAILURE = Duration.ofSeconds(5);
  /** How long the broker may take to say that it knows a message is done. */
  private static final Duration ANSWER = Duration.ofSeconds(5);
  /** The header with the id of a message. NATS names it, and knows a message that comes twice by it. */
  private static final String ID = "Nats-Msg-Id";
  private static final ObjectMapper JSON = new ObjectMapper(LongTexts.factory())
      .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS, DeserializationFeature.FAIL_ON_TRAILING_TOKENS);

  private final Connection connection;
  private final Subscription subscription;
  private final String stream;
  private final String name;
  private final Consumer<String> says;
  private final CountDownLatch stopping = new CountDownLatch(1);
  private final Thread receiving;
  private ConsumerContext consumer;
  private String lastFailure;

  /** Makes what remembers how far this receiver is, or finds the one that an earlier start has made. */
  NatsReceiver(Connection connection, String application, Subscription subscription, String stream, Consumer<String> says)
      throws IOException, JetStreamApiException {
    this.connection = connection;
    this.subscription = subscription;
    this.stream = stream;
    this.says = says;
    name = Names.consumer(application, subscription.name());
    receiving = Thread.ofPlatform().daemon().name(name).unstarted(this::receiveAll);
    consumer = consumer();
  }

  private ConsumerContext consumer() throws IOException, JetStreamApiException {
    connection.jetStreamManagement().addOrUpdateConsumer(stream, ConsumerConfiguration.builder().durable(name)
        .filterSubject(subscription.channel()).ackPolicy(AckPolicy.Explicit).ackWait(SILENCE).maxAckPending(1)
        // Whoever receives for the first time gets what is sent from now on, not the past of the stream.
        .deliverPolicy(DeliverPolicy.New).build());
    return connection.getStreamContext(stream).getConsumerContext(name);
  }

  void start() {
    receiving.start();
  }

  /** Asks it to take no other message. */
  void ask() {
    stopping.countDown();
  }

  /** Returns once the message under way is handled. */
  void await() {
    try {
      receiving.join();
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
  }

  private boolean stopped() {
    return stopping.getCount() == 0;
  }

  private void receiveAll() {
    try {
      while (!stopped()) {
        try {
          if (consumer == null) consumer = consumer();
          Message message = consumer.next(QUESTION);
          lastFailure = null;
          if (message != null) receive(message);
        } catch (InterruptedException e) {
          throw e;
        } catch (Exception e) {
          // Somebody may have removed what remembers the place in the stream, so the next try makes it again.
          consumer = null;
          tellOnce(e);
          stopping.await(FAILURE.toMillis(), TimeUnit.MILLISECONDS);
        }
      }
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
  }

  private void receive(Message message) throws Exception {
    if (stopped()) {
      message.nak();
      return;
    }
    String named = message.getHeaders() == null ? null : message.getHeaders().getFirst(ID);
    String id = named != null && !named.isEmpty() ? named : message.metaData().getStream() + ":" + message.metaData().streamSequence();
    ObjectNode payload = object(message.getData());
    if (payload == null) {
      message.term();
      says.accept("Message " + id + " on " + subscription.channel() + " is no object of JSON, so nobody can read it");
      return;
    }
    Thread alive = Thread.ofVirtual().start(() -> showLife(message));
    Outcome outcome;
    try {
      outcome = subscription.receive().apply(new Delivery(
          new cloud.debraighter.hexagon.messages.Message(id, subscription.channel(), payload), (int) message.metaData().deliveredCount()));
    } finally {
      alive.interrupt();
      alive.join();
    }
    // Without the answer of the broker the message might come again. The receiver would know it, but not in vain.
    if (outcome.isDone()) message.ackSync(ANSWER);
    else message.nakWithDelay(outcome.againAfter());
  }

  private static void showLife(Message message) {
    try {
      while (true) {
        Thread.sleep(SIGN_OF_LIFE);
        message.inProgress();
      }
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt(); // the message is handled
    }
  }

  private static ObjectNode object(byte[] data) {
    try {
      return JSON.readTree(data) instanceof ObjectNode object ? object : null;
    } catch (IOException e) {
      return null;
    }
  }

  /** The broker may be away for a while. The log hears of it once. */
  private void tellOnce(Exception e) {
    String failure = String.valueOf(e.getMessage());
    if (!failure.equals(lastFailure)) says.accept(subscription.name() + ": the broker gives no messages now: " + failure);
    lastFailure = failure;
  }
}
