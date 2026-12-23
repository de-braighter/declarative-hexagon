package cloud.debraighter.hexagon.rules;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/** Reconstructs an archived versioned decision with the compatible compiler and interpreter. */
public final class VersionedReplay {
  private VersionedReplay() {}

  public record Replay(String release, Object result, boolean allowed, Map<String, Object> projected) {}

  /** Lists archived evidence or replays one decision by its content identifier. */
  public static void main(String[] args) throws IOException {
    if (args.length == 0) {
      throw new IllegalArgumentException("Usage: VersionedReplay archive-directory [evidence-id [trusted-release-id ...]]");
    }
    DecisionArchive archive = new DecisionArchive(Path.of(args[0]));
    if (args.length == 1) archive.decisions().forEach(System.out::println);
    else if (args.length == 2) System.out.println(replay(archive, args[1]));
    else System.out.println(replay(archive, args[1], Set.copyOf(Arrays.asList(args).subList(2, args.length))));
  }

  public static Replay replay(DecisionArchive archive, String id) throws IOException {
    return replay(archive.read(id));
  }

  /** Reproduce a decision only against releases independently accepted by the caller. */
  public static Replay replay(DecisionArchive archive, String id, Set<String> trustedReleases) throws IOException {
    DecisionArchive.Evidence evidence = archive.read(id);
    if (!trustedReleases.contains(evidence.release())) {
      throw new IllegalArgumentException("Archived release is not trusted: " + evidence.release());
    }
    return replay(evidence);
  }

  private static Replay replay(DecisionArchive.Evidence evidence) {
    String id = evidence.id();
    var release = VersionedRules.load(evidence.documents());
    if (!release.release().equals(evidence.release())) {
      throw new IllegalArgumentException("Archived release does not match the policy fingerprint");
    }
    Object actual = release.selector(evidence.selector()).run(evidence.facts());
    if (!ExactValues.encode(actual).equals(ExactValues.encode(evidence.result()))) {
      throw new IllegalStateException("Archived decision did not reproduce its original result");
    }
    Object archivedResult = DecisionArchive.withEvidence(actual, id);
    boolean allowed = evidence.allow() == null || Kernel.bool(RuleOutput.select(archivedResult, evidence.allow()));
    Map<String, Object> values = new LinkedHashMap<>();
    if (allowed) {
      evidence.store().forEach((property, path) -> values.put(property, RuleOutput.select(archivedResult, path)));
    }
    return new Replay(release.release(), archivedResult, allowed, Collections.unmodifiableMap(values));
  }
}
