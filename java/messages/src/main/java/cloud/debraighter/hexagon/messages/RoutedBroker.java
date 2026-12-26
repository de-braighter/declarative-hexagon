package cloud.debraighter.hexagon.messages;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * One broker made of two: the messages that an application hides go through the one inside the process, since nobody
 * outside may see them, and all others through the one outside.
 */
public final class RoutedBroker implements Broker {
  private final Broker inside;
  private final Broker outside;
  private final Set<String> hidden = ConcurrentHashMap.newKeySet();

  public RoutedBroker(Broker inside, Broker outside) {
    this.inside = inside;
    this.outside = outside;
  }

  private Broker of(String channel) {
    return hidden.contains(channel) ? inside : outside;
  }

  @Override
  public boolean isInProcess(String channel) {
    return of(channel).isInProcess(channel);
  }

  @Override
  public Outcome publish(Delivery delivery) {
    return of(delivery.message().channel()).publish(delivery);
  }

  @Override
  public void subscribe(Subscription subscription) {
    of(subscription.channel()).subscribe(subscription);
  }

  @Override
  public void sendsOn(String channel) {
    of(channel).sendsOn(channel);
  }

  @Override
  public void hide(Set<String> channels) {
    hidden.addAll(channels);
  }

  @Override
  public void start() {
    inside.start();
    outside.start();
  }

  @Override
  public void stop() {
    outside.stop();
    inside.stop();
  }
}
