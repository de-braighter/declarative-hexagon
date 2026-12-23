package cloud.debraighter.hexagon.batch;

import cloud.debraighter.hexagon.rules.ExactValues;
import cloud.debraighter.hexagon.rules.Kernel;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Sequential delivery with independently committed source and worker state. */
public final class ChunkWorker {
  public record Delivery(String token, List<Map<String, Object>> items, String next) {
    public Delivery {
      Objects.requireNonNull(token);
      items = List.copyOf(items);
      if (token.equals(next)) throw new IllegalArgumentException("repeated continuation");
    }
  }

  public interface Source {
    /** Return only after the delivery and predecessor acknowledgement are committed. */
    Delivery request(String token, int limit) throws Exception;

    /** Acknowledge the final delivery, including an empty delivery. Retrying must be safe. */
    void finish(String token) throws Exception;
  }

  public enum Phase { READING, FINAL_PENDING, DONE }

  /** The source token is a successor while reading and the final delivery token afterwards. */
  public record State(long revision, Phase phase, String token, String checkpoint, String result) {
    public State {
      if (revision < 0) throw new IllegalArgumentException("invalid checkpoint revision");
      Objects.requireNonNull(phase);
      Objects.requireNonNull(token);
      if (phase == Phase.READING && result != null ||
          phase != Phase.READING && (checkpoint == null || result == null)) {
        throw new IllegalArgumentException("invalid worker phase");
      }
    }
  }

  public interface Checkpoints {
    State load() throws Exception;

    /** Commit atomically if the expected revision is still current. */
    boolean commit(State expected, State next) throws Exception;
  }

  /** Encoded values allow generated and interpreted executions to use the identical checkpoint. */
  public interface Fold {
    String advance(String checkpoint, String page) throws Exception;
    String finish(String checkpoint) throws Exception;
  }

  private final Source source;
  private final Checkpoints checkpoints;
  private final Fold fold;
  private final String input;
  private final Map<String, Object> context;
  private final int limit;

  public ChunkWorker(Source source, Checkpoints checkpoints, Fold fold, String input,
      Map<String, ?> context, int limit) {
    this.source = Objects.requireNonNull(source);
    this.checkpoints = Objects.requireNonNull(checkpoints);
    this.fold = Objects.requireNonNull(fold);
    this.input = Objects.requireNonNull(input);
    if (context.containsKey(input) || limit < 1 || limit == Integer.MAX_VALUE) {
      throw new IllegalArgumentException("invalid chunk binding");
    }
    this.context = ExactValues.decodeMap(ExactValues.encode(context));
    this.limit = limit;
  }

  public static Fold interpreted(Kernel.Plan plan) {
    if (!plan.streamable()) throw new IllegalArgumentException("expected a streamable array fold");
    return new Fold() {
      @Override public String advance(String checkpoint, String page) {
        return plan.advanceEncoded(checkpoint, page);
      }
      @Override public String finish(String checkpoint) {
        return plan.finishEncodedCheckpoint(checkpoint);
      }
    };
  }

  /** Execute one recoverable step. Callers may stop and restart between any of the commits. */
  public State step() throws Exception {
    State saved = checkpoints.load();
    if (saved.phase() == Phase.DONE) return saved;
    if (saved.phase() == Phase.FINAL_PENDING) {
      source.finish(saved.token());
      State done = new State(saved.revision() + 1, Phase.DONE, saved.token(), saved.checkpoint(), saved.result());
      return checkpoints.commit(saved, done) ? done : checkpoints.load();
    }
    Delivery delivery;
    try {
      delivery = source.request(saved.token(), limit);
    } catch (InterruptedException interrupted) {
      throw interrupted;
    } catch (Exception rejected) {
      // Another worker may have committed progress and acknowledged our stale token.
      State current;
      try {
        current = checkpoints.load();
      } catch (Exception reloadFailure) {
        rejected.addSuppressed(reloadFailure);
        throw rejected;
      }
      if (current.revision() > saved.revision()) return current;
      throw rejected;
    }
    if (!saved.token().equals(delivery.token())) throw new IllegalStateException("unexpected delivery");
    Map<String, Object> page = new LinkedHashMap<>(context);
    page.put(input, delivery.items());
    String nextCheckpoint = fold.advance(saved.checkpoint(), ExactValues.encode(page));
    State next;
    if (delivery.next() == null) {
      String result = fold.finish(nextCheckpoint);
      next = new State(saved.revision() + 1, Phase.FINAL_PENDING, delivery.token(), nextCheckpoint, result);
    } else {
      next = new State(saved.revision() + 1, Phase.READING, delivery.next(), nextCheckpoint, null);
    }
    // Only durable checkpoint progress authorizes the next request, or the final acknowledgement.
    return checkpoints.commit(saved, next) ? next : checkpoints.load();
  }

  public Object run() throws Exception {
    State state;
    do {
      state = step();
    } while (state.phase() != Phase.DONE);
    return ExactValues.decode(state.result());
  }
}
