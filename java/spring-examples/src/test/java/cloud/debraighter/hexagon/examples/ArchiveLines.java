package cloud.debraighter.hexagon.examples;

import cloud.debraighter.hexagon.rules.DecisionArchive;
import cloud.debraighter.hexagon.rules.Kernel;
import cloud.debraighter.hexagon.rules.VersionedReplay;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/** The reading of a line of archive.jsonl and Java's answer to it, shared by the writer and the test. */
final class ArchiveLines {
  /** Lines hold values nested past the bound of ExactValues' read, which is near Jackson's default bound. */
  private static final int LINE_NESTING = 4_000;
  static final ObjectMapper JSON = new ObjectMapper(com.fasterxml.jackson.core.JsonFactory.builder()
      .streamReadConstraints(com.fasterxml.jackson.core.StreamReadConstraints.builder()
          .maxNestingDepth(LINE_NESTING).build())
      .streamWriteConstraints(com.fasterxml.jackson.core.StreamWriteConstraints.builder()
          .maxNestingDepth(LINE_NESTING).build())
      .build());
  private static final String NUMBER = "$number";

  private ArchiveLines() {}

  /** A value of a line, each `{"$number": "n/d"}` as the rational it writes. */
  static Object valueOf(JsonNode node) {
    if (node == null || node.isNull()) return null;
    if (node.isBoolean()) return node.booleanValue();
    if (node.isTextual()) return node.textValue();
    if (node.isNumber()) return Kernel.number(node.asText());
    if (node.isArray()) {
      List<Object> items = new ArrayList<>();
      node.forEach(item -> items.add(valueOf(item)));
      return items;
    }
    if (node.size() == 1 && node.path(NUMBER).isTextual()) return rationalOf(node.get(NUMBER).textValue());
    Map<String, Object> fields = new LinkedHashMap<>();
    node.properties().forEach(entry -> fields.put(entry.getKey(), valueOf(entry.getValue())));
    return fields;
  }

  private static Kernel.Rational rationalOf(String text) {
    String[] parts = text.split("/", -1);
    return new Kernel.Rational(new BigInteger(parts[0]), parts.length == 2 ? new BigInteger(parts[1]) : BigInteger.ONE);
  }

  @SuppressWarnings("unchecked")
  static <V> Map<String, V> mappingOf(JsonNode node) {
    // A null stays null, so a record of a null mapping reaches the archive's own check (ARCHIVE.md C1).
    return node == null || node.isNull() ? null : (Map<String, V>) valueOf(node);
  }

  static String textOrNull(JsonNode row, String name) {
    JsonNode node = row.get(name);
    return node == null || node.isNull() ? null : node.textValue();
  }

  static String recordInto(DecisionArchive archive, JsonNode row) {
    return archive.record(row.required("release").textValue(), mappingOf(row.required("documents")),
        row.required("selector").textValue(), mappingOf(row.required("facts")), valueOf(row.get("result")),
        mappingOf(row.required("inputs")), textOrNull(row, "allow"), mappingOf(row.required("store")));
  }

  static String identifierOf(JsonNode row) {
    return DecisionArchive.identify(row.required("release").textValue(), mappingOf(row.required("documents")),
        row.required("selector").textValue(), mappingOf(row.required("facts")), valueOf(row.get("result")),
        mappingOf(row.required("inputs")), textOrNull(row, "allow"), mappingOf(row.required("store")));
  }

  /**
   * Writes a line's archive into a directory: a text, bytes as `{"base64": …}`, a folder as `{"folder": true}`, or a
   * symbolic link as `{"link": target}`, whose target is named from the link's folder.
   */
  static void materialize(JsonNode row, Path directory) throws IOException {
    for (var file : row.path("files").properties()) {
      Path path = directory.resolve(file.getKey());
      JsonNode content = file.getValue();
      if (content.path("folder").asBoolean(false)) {
        Files.createDirectories(path);
        continue;
      }
      Files.createDirectories(path.getParent());
      if (content.has("link")) {
        Files.createSymbolicLink(path, Path.of(content.required("link").textValue()));
      } else if (content.isTextual()) {
        Files.writeString(path, content.textValue(), StandardCharsets.UTF_8);
      } else {
        Files.write(path, java.util.Base64.getDecoder().decode(content.required("base64").textValue()));
      }
    }
  }

  static Object canonical(Object value) {
    return WriteCompositionAnswers.canonical(value);
  }

  static ObjectNode evidenceOf(DecisionArchive.Evidence evidence) {
    Map<String, Object> fields = new LinkedHashMap<>();
    fields.put("release", evidence.release());
    fields.put("documents", new TreeMap<>(evidence.documents()));
    fields.put("selector", evidence.selector());
    fields.put("facts", canonical(evidence.facts()));
    fields.put("result", canonical(evidence.result()));
    fields.put("inputs", new TreeMap<>(evidence.inputs()));
    fields.put("allow", evidence.allow());
    fields.put("store", new TreeMap<>(evidence.store()));
    return JSON.valueToTree(fields);
  }

  static ObjectNode replayOf(VersionedReplay.Replay replay) {
    Map<String, Object> fields = new LinkedHashMap<>();
    fields.put("release", replay.release());
    fields.put("result", canonical(replay.result()));
    fields.put("allowed", replay.allowed());
    fields.put("projected", canonical(replay.projected()));
    return JSON.valueToTree(fields);
  }

  static Set<String> trustedOf(JsonNode row) {
    if (!row.has("trusted")) return null;
    Set<String> trusted = new LinkedHashSet<>();
    row.get("trusted").forEach(release -> trusted.add(release.textValue()));
    return trusted;
  }
}
