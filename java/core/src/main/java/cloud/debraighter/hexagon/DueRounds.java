package cloud.debraighter.hexagon;

import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;

/**
 * Looks each minute for the items whose actions are due, and calls the actions as a message would. Nobody calls them,
 * so no role is asked for. An action leads out of its states, which keeps a second instance from doing it again. What
 * fails stays due and is tried again in the next round; the operator hears of it once.
 */
final class DueRounds implements AutoCloseable {
  private static final Duration ROUND = Duration.ofMinutes(1);
  /** How many items are read at once. */
  private static final int MOST_AT_ONCE = 100;
  /** Another instance or a person was faster, or has removed the item. If it is still due, the next round finds it. */
  private static final Set<Integer> DONE_MEANWHILE = Set.of(404, 409);

  /** @param name what is done, such as /bills remind, as a message names its receiver */
  private record DueAction(String name, Operation<String, ?> operation, Resource.Transition transition, DueItems items, Part useCases) {}

  private final Supplier<LocalDate> today;
  private final Duration pause;
  private final List<DueAction> actions = new ArrayList<>();
  private Set<String> failedBefore = Set.of();
  private Thread rounds;
  private volatile boolean stopped;

  DueRounds(Supplier<LocalDate> today) {
    this(today, ROUND);
  }

  DueRounds(Supplier<LocalDate> today, Duration pause) {
    this.today = today;
    this.pause = pause;
  }

  /** Takes the actions of a resource into the rounds. */
  void add(Resource resource, Part store, Part useCases) {
    resource.actions().forEach((action, transition) -> {
      if (transition.due() == null) return;
      if (!(store instanceof DueItems items)) {
        throw new IllegalArgumentException("the driven adapter in the registry does not find the items for which '" + action + "' is due");
      }
      actions.add(new DueAction(resource.path() + " " + action, Operation.action(action), transition, items, useCases));
    });
  }

  /** Does the first round, and then one each minute on a thread of its own. Whoever calls next finds its work done. */
  void start() {
    if (actions.isEmpty()) return;
    round();
    rounds = Thread.ofPlatform().daemon().name("due actions").start(this::run);
  }

  private void run() {
    while (pause()) round();
  }

  /** Answers whether to go on. */
  private synchronized boolean pause() {
    long end = System.nanoTime() + pause.toNanos();
    try {
      for (long left = pause.toNanos(); left > 0 && !stopped; left = end - System.nanoTime()) {
        wait(Math.max(1, left / 1_000_000));
      }
    } catch (InterruptedException e) {
      return false;
    }
    return !stopped;
  }

  private void round() {
    Set<String> failed = new HashSet<>();
    for (DueAction action : actions) {
      try {
        doAll(action, failed);
      } catch (RuntimeException e) {
        tell("What is due for " + action.name() + " cannot be found now: " + e.getMessage(), failed);
      }
    }
    failedBefore = failed;
  }

  private void doAll(DueAction action, Set<String> failed) {
    LocalDate latest = action.transition().due().latest(today.get());
    List<String> ids = find(action, latest, "");
    while (!ids.isEmpty()) {
      for (String id : ids) {
        if (stopped) return;
        act(action, id, failed);
      }
      ids = ids.size() < MOST_AT_ONCE ? List.of() : find(action, latest, ids.getLast());
    }
  }

  private static List<String> find(DueAction action, LocalDate latest, String behind) {
    return action.items().due(action.transition().from(), action.transition().due().date(), latest, behind, MOST_AT_ONCE);
  }

  private void act(DueAction action, String id, Set<String> failed) {
    try {
      action.useCases().call(action.operation(), id);
    } catch (RuntimeException e) {
      if (e instanceof Problem problem && DONE_MEANWHILE.contains(problem.status)) return;
      tell(action.name() + " is due for " + id + ", but it failed: " + e.getMessage(), failed);
    }
  }

  private void tell(String failure, Set<String> failed) {
    if (!failedBefore.contains(failure)) Failures.report(failure);
    failed.add(failure);
  }

  /** Ends the action under way and begins no other. */
  @Override
  public void close() {
    synchronized (this) {
      stopped = true;
      notifyAll();
    }
    if (rounds == null || rounds == Thread.currentThread()) return;
    try {
      rounds.join();
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
  }
}
