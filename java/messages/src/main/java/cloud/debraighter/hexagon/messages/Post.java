package cloud.debraighter.hexagon.messages;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.function.Consumer;

/**
 * Sends the kept messages of one part of an application, each until the broker has it. It goes in rounds, one at a
 * time, on a thread of its own, and each round goes on until no message is due.
 */
public final class Post {
  /** How often it looks for messages that another instance has left. */
  private static final Duration ROUND = Duration.ofSeconds(5);
  private static final Duration FORGETTING = Duration.ofHours(1);

  private final Postbox postbox;
  private final Broker broker;
  private final Consumer<String> says;
  private final Map<String, CountDownLatch> waiting = new ConcurrentHashMap<>();
  private Thread rounds;
  private boolean asked;
  private volatile boolean stopped;
  private long nextRound = System.nanoTime();
  private long nextForgetting = System.nanoTime();
  private String lastFailure;

  /** @param says hears what is worth knowing about the messages, never their content */
  public Post(Postbox postbox, Broker broker, Consumer<String> says) {
    this.postbox = postbox;
    this.broker = broker;
    this.says = says;
  }

  Postbox postbox() {
    return postbox;
  }

  Broker broker() {
    return broker;
  }

  void say(String line) {
    says.accept(line);
  }

  /** Begins to send. The tables have to be there by now. */
  synchronized void start() {
    if (rounds == null && !stopped) rounds = Thread.ofPlatform().daemon().name("messages").start(this::run);
  }

  /** Starts a round, or asks the one under way to look once more. */
  synchronized void wake() {
    asked = true;
    notifyAll();
  }

  /** Returns once the message has been tried, or once a round could not get to it, because others stand before it. */
  void await(Message message) {
    CountDownLatch tried = new CountDownLatch(1);
    waiting.put(message.id(), tried);
    wake();
    if (stopped) return;
    try {
      tried.await();
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
  }

  /** Ends the message under way and sends no other. What is left goes out after the next start. */
  public void stop() {
    Thread ending;
    synchronized (this) {
      stopped = true;
      ending = rounds;
      notifyAll();
    }
    try {
      if (ending != null) ending.join();
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
    waiting.values().forEach(CountDownLatch::countDown);
  }

  private void run() {
    while (waitForRound()) {
      List<String> before = new ArrayList<>(waiting.keySet());
      try {
        sendDue();
        if (nextForgetting <= System.nanoTime()) {
          postbox.forgetOldNotes();
          nextForgetting = System.nanoTime() + FORGETTING.toNanos();
        }
        lastFailure = null;
      } catch (RuntimeException e) {
        tellOnce(e);
      }
      before.forEach(this::endWait);
    }
  }

  /** Answers false when there is no other round. */
  private synchronized boolean waitForRound() {
    try {
      while (!stopped && !asked) {
        long left = Duration.ofNanos(nextRound - System.nanoTime()).toMillis();
        if (left <= 0) break;
        wait(left);
      }
    } catch (InterruptedException e) {
      return false;
    }
    asked = false;
    nextRound = System.nanoTime() + ROUND.toNanos();
    return !stopped;
  }

  private void sendDue() {
    while (!stopped) {
      Message sent = postbox.sendNext(this::publish);
      if (sent == null) return;
      endWait(sent.id());
    }
  }

  /** A broker that is away gets the message later, however long that takes. */
  private Outcome publish(Delivery delivery) {
    Outcome outcome;
    try {
      outcome = broker.publish(delivery);
    } catch (RuntimeException e) {
      Message message = delivery.message();
      say("Message " + message.id() + " on " + message.channel() + " could not be sent yet: " + e.getMessage());
      outcome = new Outcome(Retries.pauseAfter(delivery.attempt()));
    }
    if (!outcome.isDone()) comeBackAfter(outcome.againAfter());
    return outcome;
  }

  private synchronized void comeBackAfter(Duration pause) {
    long again = System.nanoTime() + pause.toNanos();
    if (again - nextRound < 0) nextRound = again;
  }

  /** The database may be away for a while. The next round tries again, and the log hears of it once. */
  private void tellOnce(RuntimeException e) {
    if (!String.valueOf(e.getMessage()).equals(lastFailure)) say("The kept messages cannot be sent now: " + e.getMessage());
    lastFailure = String.valueOf(e.getMessage());
  }

  private void endWait(String id) {
    CountDownLatch tried = waiting.remove(id);
    if (tried != null) tried.countDown();
  }
}
