package cloud.debraighter.hexagon.messages;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * A broker inside the process. It delivers at once, to receivers in the same process only, one after another in the
 * order they subscribed. It keeps nothing. Whether a message comes again is up to the sender, who asks the receivers
 * that had it once more, too.
 */
public final class ProcessBroker implements Broker {
  private final Map<String, List<Subscription>> subscriptions = new ConcurrentHashMap<>();
  private final BiConsumer<Message, RuntimeException> lost;

  /** @param says hears of a message that a receiver could not handle and that nobody keeps for it */
  public ProcessBroker(Consumer<String> says) {
    // Without the content of the message, which may be personal.
    this((message, problem) -> says.accept(
        "Message " + message.id() + " on " + message.channel() + " is lost, since a receiver could not handle it"));
  }

  ProcessBroker(BiConsumer<Message, RuntimeException> lost) {
    this.lost = lost;
  }

  @Override
  public boolean isInProcess(String channel) {
    return true;
  }

  /** Done once every receiver is, and otherwise after the longest pause that one of them asks for. */
  @Override
  public Outcome publish(Delivery delivery) {
    List<Outcome> outcomes = new ArrayList<>();
    subscriptions.getOrDefault(delivery.message().channel(), List.of())
        .forEach(subscription -> outcomes.add(deliver(subscription, delivery)));
    return outcomes.stream().filter(outcome -> !outcome.isDone()).max(Comparator.comparing(Outcome::againAfter)).orElse(Outcome.DONE);
  }

  /** A receiver that fails must not fail the sender, whose change is stored by now, nor the other receivers. */
  private Outcome deliver(Subscription subscription, Delivery delivery) {
    Message message = delivery.message();
    try {
      return subscription.receive().apply(new Delivery(
          new Message(message.id(), message.channel(), message.payload().deepCopy()), delivery.attempt()));
    } catch (RuntimeException e) {
      lost.accept(message, e);
      return Outcome.DONE;
    }
  }

  @Override
  public void subscribe(Subscription subscription) {
    subscriptions.computeIfAbsent(subscription.channel(), key -> new CopyOnWriteArrayList<>()).add(subscription);
  }
}
