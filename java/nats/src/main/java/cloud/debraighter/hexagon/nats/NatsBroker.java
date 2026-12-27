package cloud.debraighter.hexagon.nats;

import cloud.debraighter.hexagon.messages.Broker;
import cloud.debraighter.hexagon.messages.Delivery;
import cloud.debraighter.hexagon.messages.Message;
import cloud.debraighter.hexagon.messages.Outcome;
import cloud.debraighter.hexagon.messages.Subscription;
import io.nats.client.Connection;
import io.nats.client.ConnectionListener.Events;
import io.nats.client.ErrorListener;
import io.nats.client.JetStreamApiException;
import io.nats.client.Nats;
import io.nats.client.Options;
import io.nats.client.PublishOptions;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

/**
 * NATS, whose streams keep the messages. The environment makes the streams, since it decides how long and how often a
 * message is kept. The application makes what remembers how far each of its receivers is.
 */
public final class NatsBroker implements Broker, AutoCloseable {
  private static final int FOREVER = -1;

  private final Connection connection;
  private final String application;
  private final Consumer<String> says;
  private final Set<String> sent = ConcurrentHashMap.newKeySet();
  private final List<Subscription> subscriptions = new CopyOnWriteArrayList<>();
  private final List<NatsReceiver> receivers = new CopyOnWriteArrayList<>();

  private NatsBroker(Connection connection, String application, Consumer<String> says) {
    this.connection = connection;
    this.application = application;
    this.says = says;
  }

  /**
   * @param application its name, which no other application at the broker may have
   * @param says hears when the broker goes away and comes back
   */
  public static NatsBroker connect(NatsAddress address, String application, Consumer<String> says) throws IOException {
    AtomicReference<Exception> reason = new AtomicReference<>();
    AtomicBoolean reached = new AtomicBoolean();
    Options.Builder options = new Options.Builder().servers(address.servers().toArray(String[]::new)).connectionName(application)
        // A broker that is away for a while must not end the application, whose messages wait beside its items.
        .maxReconnects(FOREVER)
        .errorListener(new ErrorListener() { // its own would write into the log what the calls report anyway
          @Override
          public void exceptionOccurred(Connection connection, Exception problem) {
            reason.set(problem);
          }
        })
        .connectionListener((connection, event) -> {
          if (event == Events.DISCONNECTED && reached.get()) says.accept("The broker is away. Messages wait until it is back");
          if (event == Events.RECONNECTED) says.accept("The broker is back");
        });
    if (address.user() != null) options.userInfo(address.user(), address.password());
    try {
      Connection connection = Nats.connect(options.build());
      reached.set(true);
      return new NatsBroker(connection, application, says);
    } catch (IOException e) {
      // The client says only that it could not connect. Why, such as a certificate that nobody trusts, it tells its listener.
      String why = reason.get() == null ? "" : ": " + rootOf(reason.get()).getMessage();
      throw new IOException("The broker cannot be reached: " + e.getMessage() + why, e);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IOException("The broker cannot be reached", e);
    }
  }

  private static Throwable rootOf(Throwable problem) {
    return problem.getCause() == null ? problem : rootOf(problem.getCause());
  }

  @Override
  public boolean isInProcess(String channel) {
    return false;
  }

  @Override
  public void sendsOn(String channel) {
    sent.add(channel);
  }

  @Override
  public void subscribe(Subscription subscription) {
    subscriptions.add(subscription);
  }

  /** Returns once a stream keeps the message. The id lets NATS drop one that it has kept a moment ago. */
  @Override
  public Outcome publish(Delivery delivery) {
    Message message = delivery.message();
    try {
      connection.jetStream().publish(message.channel(), message.payload().toString().getBytes(StandardCharsets.UTF_8),
          PublishOptions.builder().messageId(message.id()).build());
      return Outcome.DONE;
    } catch (IOException | JetStreamApiException e) {
      throw new IllegalStateException(e.getMessage(), e);
    }
  }

  /** Finds the stream of every channel, or names all channels without one, and begins to receive. */
  @Override
  public void start() {
    Set<String> channels = new TreeSet<>(sent);
    subscriptions.forEach(subscription -> channels.add(subscription.channel()));
    Map<String, String> streams = new HashMap<>();
    List<String> problems = new ArrayList<>();
    try {
      for (String channel : channels) {
        String problem = Names.problemOf(channel);
        List<String> found = problem == null ? connection.jetStreamManagement().getStreamNames(channel) : List.of();
        if (found.isEmpty()) problems.add(problem == null ? "the broker has no stream for the channel " + channel : problem);
        else streams.put(channel, found.getFirst());
      }
      if (!problems.isEmpty()) {
        throw new IllegalStateException("The broker does not fit the application:\n- " + String.join("\n- ", problems));
      }
      for (Subscription subscription : subscriptions) {
        receivers.add(new NatsReceiver(connection, application, subscription, streams.get(subscription.channel()), says));
      }
    } catch (IOException | JetStreamApiException e) {
      throw new IllegalStateException("The broker offers no JetStream, which keeps the messages: " + e.getMessage(), e);
    }
    receivers.forEach(NatsReceiver::start);
  }

  @Override
  public void stop() {
    receivers.forEach(NatsReceiver::ask);
    receivers.forEach(NatsReceiver::await);
  }

  @Override
  public void close() {
    stop();
    try {
      connection.close();
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
  }
}
