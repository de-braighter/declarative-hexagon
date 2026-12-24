package cloud.debraighter.hexagon.rules;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;

/** Durable, content-addressed evidence of evaluated versioned decisions. */
public final class DecisionArchive {
  private final Path directory;

  public DecisionArchive(Path directory) {
    this.directory = directory.toAbsolutePath().normalize();
  }

  /** Deployment may redirect the archive while keeping the declared default location. */
  public static DecisionArchive at(Path configured) {
    String override = System.getProperty("hexagon.archive.dir");
    Path directory = override == null ? configured : Path.of(override);
    if (directory == null) throw new IllegalStateException("Set hexagon.archive.dir to the deployment archive directory");
    return new DecisionArchive(directory);
  }

  /**
   * Persist the release sources and the exact facts and result. Returns the evidence identifier. Evidence that a read
   * would refuse is refused before anything is written, so no record names evidence that an audit cannot open
   * (ARCHIVE.md C1).
   */
  public String record(String release, Map<String, String> documents, String selector,
      Map<String, ?> facts, Object result, Map<String, String> inputs, String allow, Map<String, String> store) {
    String sources = ExactValues.encode(documents);
    String contents = entry(release, hash(sources), selector, facts, result, inputs, allow, store);
    String id = hash(contents);
    requireReadable(id, contents, sources);
    try {
      save(directory.resolve("releases"), hash(sources), sources);
      save(directory.resolve("decisions"), id, contents);
      return id;
    } catch (IOException failure) {
      throw new IllegalStateException("Could not preserve decision evidence", failure);
    }
  }

  /** Compute the evidence ID without writing, including for independent startup examples; refuses as a record does. */
  public static String identify(String release, Map<String, String> documents, String selector,
      Map<String, ?> facts, Object result, Map<String, String> inputs, String allow, Map<String, String> store) {
    String sources = ExactValues.encode(documents);
    String contents = entry(release, hash(sources), selector, facts, result, inputs, allow, store);
    String id = hash(contents);
    requireReadable(id, contents, sources);
    return id;
  }

  private static void requireReadable(String id, String contents, String sources) {
    Map<String, Object> entry = object(ExactValues.decode(contents));
    evidenceOf(id, entry, object(ExactValues.decode(sources)));
  }

  private static String entry(String release, String documentId, String selector, Map<String, ?> facts,
      Object result, Map<String, String> inputs, String allow, Map<String, String> store) {
    Map<String, Object> entry = new LinkedHashMap<>();
    entry.put("format", "hexagon-decision/1");
    entry.put("release", release);
    entry.put("documents", documentId);
    entry.put("selector", selector);
    entry.put("facts", facts);
    entry.put("result", result);
    entry.put("inputs", inputs);
    entry.put("allow", allow);
    entry.put("store", store);
    return ExactValues.encode(entry);
  }

  /** Make the archive identifier available to the managed output binding. */
  public static Map<String, Object> withEvidence(Object result, String id) {
    Map<String, Object> extended = new LinkedHashMap<>(object(result));
    extended.put("evidence", id);
    return java.util.Collections.unmodifiableMap(extended);
  }

  /** A compact list of retained decision identifiers. */
  public java.util.List<String> decisions() throws IOException {
    Path decisions = directory.resolve("decisions");
    if (!Files.exists(decisions)) return java.util.List.of();
    try (var files = Files.list(decisions)) {
      return files.filter(Files::isRegularFile).map(path -> path.getFileName().toString())
          .filter(DecisionArchive::validId).sorted().toList();
    }
  }

  /** Read and verify both content-addressed objects before replay. */
  public Evidence read(String id) throws IOException {
    Map<String, Object> entry = object(ExactValues.decode(readVerified(directory.resolve("decisions"), id)));
    if (!"hexagon-decision/1".equals(entry.get("format"))) {
      throw new IllegalArgumentException("Unsupported decision archive format");
    }
    String documentId = text(entry, "documents");
    Map<String, Object> sourceValues = object(ExactValues.decode(readVerified(directory.resolve("releases"), documentId)));
    return evidenceOf(id, entry, sourceValues);
  }

  private static Evidence evidenceOf(String id, Map<String, Object> entry, Map<String, Object> sourceValues) {
    Map<String, String> documents = strings(sourceValues);
    return new Evidence(id, text(entry, "release"), documents, text(entry, "selector"),
        object(entry.get("facts")), entry.get("result"), strings(object(entry.get("inputs"))), allow(entry),
        strings(object(entry.get("store"))));
  }

  /** An allow of another kind is refused by its name, as every other member is (ARCHIVE.md C2). */
  private static String allow(Map<String, Object> entry) {
    Object allow = entry.get("allow");
    if (allow != null && !(allow instanceof String)) throw new IllegalArgumentException("Invalid archive property allow");
    return (String) allow;
  }

  public record Evidence(String id, String release, Map<String, String> documents, String selector,
      Map<String, Object> facts, Object result, Map<String, String> inputs, String allow, Map<String, String> store) {}

  public static String documentId(Map<String, String> documents) {
    return hash(ExactValues.encode(documents));
  }

  /** Verify the exact release documents packaged with a generated application. */
  public static Map<String, String> documents(Class<?> owner, String resource, String expectedId) {
    try (var input = owner.getResourceAsStream(resource)) {
      if (input == null) throw new IOException("Missing archived release resource " + resource);
      String contents = new String(input.readAllBytes(), StandardCharsets.UTF_8);
      int separator = contents.indexOf('\n');
      if (separator < 0 || !contents.startsWith("// Generated from ")) throw new IOException("Invalid release resource");
      String encoded = contents.substring(separator + 1);
      if (!hash(encoded).equals(expectedId)) throw new IOException("Generated release documents differ from their fingerprint");
      return strings(object(ExactValues.decode(encoded)));
    } catch (IOException failure) {
      throw new IllegalStateException("Could not read release documents", failure);
    }
  }

  private static Map<String, String> strings(Map<String, Object> values) {
    Map<String, String> result = new LinkedHashMap<>();
    values.forEach((name, value) -> {
      if (!(value instanceof String text)) throw new IllegalArgumentException("Invalid archive value for " + name);
      result.put(name, text);
    });
    return Map.copyOf(result);
  }

  @SuppressWarnings("unchecked")
  private static Map<String, Object> object(Object value) {
    if (!(value instanceof Map<?, ?>)) throw new IllegalArgumentException("Expected an archive record");
    return (Map<String, Object>) value;
  }

  private static String text(Map<String, Object> entry, String property) {
    if (!(entry.get(property) instanceof String text)) {
      throw new IllegalArgumentException("Missing archive property " + property);
    }
    return text;
  }

  private static boolean validId(String id) {
    return id != null && id.matches("[0-9a-f]{64}");
  }

  private static String readVerified(Path base, String id) throws IOException {
    if (!validId(id)) throw new IllegalArgumentException("Invalid archive identifier");
    String contents = Files.readString(base.resolve(id), StandardCharsets.UTF_8);
    if (!id.equals(hash(contents))) throw new IOException("Archive content differs from its identifier: " + id);
    return contents;
  }

  private static void save(Path base, String id, String contents) throws IOException {
    Files.createDirectories(base);
    Path file = base.resolve(id);
    if (Files.exists(file)) {
      readVerified(base, id);
      return;
    }
    Path temporary = Files.createTempFile(base, "decision-", ".tmp");
    try {
      Files.writeString(temporary, contents, StandardCharsets.UTF_8);
      try (var channel = java.nio.channels.FileChannel.open(temporary, java.nio.file.StandardOpenOption.WRITE)) {
        channel.force(true);
      }
      try {
        Files.move(temporary, file);
      } catch (FileAlreadyExistsException existing) {
        readVerified(base, id);
      }
    } finally {
      Files.deleteIfExists(temporary);
    }
  }

  private static String hash(String contents) {
    try {
      return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
          .digest(contents.getBytes(StandardCharsets.UTF_8)));
    } catch (NoSuchAlgorithmException impossible) {
      throw new IllegalStateException(impossible);
    }
  }
}
