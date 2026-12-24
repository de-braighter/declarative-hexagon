package cloud.debraighter.hexagon.rules;

import static cloud.debraighter.hexagon.rules.RuleYaml.*;

import cloud.debraighter.hexagon.rules.Kernel.Plan;
import cloud.debraighter.hexagon.rules.Kernel.Type;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** A policy release with verified, externally trusted pins for immutable predicate versions. */
public final class VersionedRules {
  private final Map<String, String> documents;
  private final Map<String, Plan> definitions;
  private final Map<String, String> pins;
  private static final String SCHEMA_PREFIX = "schema:";
  private final String release;
  private final String sourceFingerprint;

  private VersionedRules(Map<String, String> documents) {
    this.documents = Collections.unmodifiableMap(new LinkedHashMap<>(documents));
    Map<String, Object> source = RuleYaml.read(requiredDocument(this.documents, "rules"), "rules");
    Map<String, Object> trusted = RuleYaml.read(requiredDocument(this.documents, "pins"), "pins");
    Map<String, Map<String, Object>> schemaSources = schemaSourcesOf(this.documents, Set.of("rules", "pins"));
    definitions = RuleCompiler.compile(source, new RuleTypes(Map.of(), schemaSources));
    require(!trusted.isEmpty(), "expected trusted version pins");
    Map<String, String> verified = new LinkedHashMap<>();
    trusted.forEach((name, value) -> {
      String expected = text(value, "fingerprint");
      require(expected.matches("[0-9a-f]{64}"), "invalid version pin '" + name + "'");
      Plan plan = definitions.get(name);
      require(plan != null, "missing pinned version '" + name + "'");
      require(plan.returns() != null && plan.returns().kind() == Kernel.Kind.BOOLEAN
          && !plan.returns().nullable(), "pinned version must return a Boolean: " + name);
      String actual = ruleFingerprint(mapping(source.get(name), name), plan);
      require(actual.equals(expected), "changed pinned version '" + name + "'");
      verified.put(name, actual);
    });
    pins = Collections.unmodifiableMap(verified);
    sourceFingerprint = RuleFingerprint.hash(source);
    release = RuleFingerprint.hash(Map.of("rules", source, "pins", pins, "schemas", schemaSources));
  }

  public static VersionedRules load(Path rules, Path pins, Map<String, Path> schemas) throws IOException {
    return load(rules, pins, schemas, Map.of());
  }

  /** Check a successor release against pins retained by the trusted predecessor, independently of its files. */
  public static VersionedRules load(Path rules, Path pins, Map<String, Path> schemas,
      Map<String, String> predecessorPins) throws IOException {
    Map<String, String> documents = new LinkedHashMap<>();
    documents.put("rules", Files.readString(rules));
    documents.put("pins", Files.readString(pins));
    for (var schema : schemas.entrySet()) {
      documents.put(SCHEMA_PREFIX + schema.getKey(), Files.readString(schema.getValue()));
    }
    return load(documents, predecessorPins);
  }

  /** Rebuild an archived release from its original documents, with no mutable file lookups. */
  public static VersionedRules load(Map<String, String> documents) {
    return load(documents, Map.of());
  }

  public static VersionedRules load(Map<String, String> documents, Map<String, String> predecessorPins) {
    Map<String, String> retained = Map.copyOf(predecessorPins);
    VersionedRules successor = new VersionedRules(documents);
    retained.forEach((name, expected) -> require(expected.equals(successor.pins.get(name)),
        "missing or replaced predecessor pin '" + name + "'"));
    return successor;
  }

  private static String requiredDocument(Map<String, String> documents, String name) {
    String value = documents.get(name);
    require(value != null, "missing policy document '" + name + "'");
    return value;
  }

  public Map<String, String> documents() {
    return documents;
  }

  public Map<String, Plan> definitions() {
    return definitions;
  }

  public Map<String, String> pins() {
    return pins;
  }

  public String release() {
    return release;
  }

  public String sourceFingerprint() {
    return sourceFingerprint;
  }

  /** A selector may name only verified versions of one predicate contract. */
  public VersionedPlan selector(String name) {
    Plan selector = definitions.get(name);
    require(selector != null, "unknown version selector '" + name + "'");
    Type result = selector.returns();
    require(result != null && result.kind() == Kernel.Kind.STRING && !result.nullable()
        && !result.choices().isEmpty(), "selector must declare a closed string enumeration: " + name);
    Map<String, Plan> versions = new LinkedHashMap<>();
    Map<String, String> versionsByFolded = new LinkedHashMap<>();
    versionsByFolded.put(name.toLowerCase(Locale.ROOT), name);
    for (String candidate : result.choices()) {
      require(pins.containsKey(candidate), "unregistered version '" + candidate + "'");
      // The generated path writes one class per version and one for the selector, so names that differ in case alone
      // would clash there.
      String other = versionsByFolded.putIfAbsent(candidate.toLowerCase(Locale.ROOT), candidate);
      require(other == null, "names of a selector and its versions that differ in case alone: '" + other + "' and '" + candidate + "'");
      versions.put(candidate, definitions.get(candidate));
    }
    return new VersionedPlan(selector, versions, release, documents);
  }

  /**
   * Calculates candidate pin values for an intentional new release. Existing pins must come from
   * the trusted predecessor and must be retained unchanged.
   */
  public static Map<String, String> fingerprints(Path rules, Map<String, Path> schemas) throws IOException {
    Map<String, String> documents = new LinkedHashMap<>();
    documents.put("rules", Files.readString(rules));
    for (var schema : schemas.entrySet()) {
      documents.put(SCHEMA_PREFIX + schema.getKey(), Files.readString(schema.getValue()));
    }
    return fingerprints(documents);
  }

  /**
   * Calculates candidate pin values from documents held in memory: `rules`, and `schema:<name>` for each schema it
   * references, as an archived or a shared case holds them.
   */
  public static Map<String, String> fingerprints(Map<String, String> documents) {
    Map<String, Object> source = RuleYaml.read(requiredDocument(documents, "rules"), "rules");
    Map<String, Map<String, Object>> schemaSources = schemaSourcesOf(documents, Set.of("rules"));
    Map<String, Plan> plans = RuleCompiler.compile(source, new RuleTypes(Map.of(), schemaSources));
    Map<String, String> candidates = new LinkedHashMap<>();
    plans.forEach((name, plan) -> {
      if (plan.returns() != null && plan.returns().kind() == Kernel.Kind.BOOLEAN && !plan.returns().nullable()) {
        candidates.put(name, ruleFingerprint(mapping(source.get(name), name), plan));
      }
    });
    return Collections.unmodifiableMap(candidates);
  }

  /** Reads each schema document in document order and refuses a document of no allowed name. */
  private static Map<String, Map<String, Object>> schemaSourcesOf(Map<String, String> documents, Set<String> allowed) {
    Map<String, Map<String, Object>> schemaSources = new LinkedHashMap<>();
    documents.forEach((key, value) -> {
      if (key.startsWith(SCHEMA_PREFIX)) {
        require(key.length() > SCHEMA_PREFIX.length(), "empty schema name");
        schemaSources.put(key.substring(SCHEMA_PREFIX.length()), RuleYaml.read(value, key));
      } else {
        require(allowed.contains(key), "unknown policy document '" + key + "'");
      }
    });
    return schemaSources;
  }

  /**
   * Scalar rule hashes are identical to the exploration's canonical parsed YAML fingerprints.
   * References also pin their resolved contracts so a changed OpenAPI type cannot change a version.
   */
  private static String ruleFingerprint(Map<String, Object> source, Plan plan) {
    Map<String, Object> contracts = new LinkedHashMap<>();
    mapping(source.get("inputs"), "inputs").forEach((name, spec) -> {
      if (reference(spec)) contracts.put("input:" + name, contract(plan.inputs().get(name)));
    });
    if (reference(source.get("returns"))) contracts.put("returns", contract(plan.returns()));
    return RuleFingerprint.hash(contracts.isEmpty() ? source : Map.of("rule", source, "contracts", contracts));
  }

  private static boolean reference(Object spec) {
    return spec instanceof String value && value.contains("#");
  }

  private static Map<String, Object> contract(Type type) {
    Map<String, Object> fields = new LinkedHashMap<>();
    type.fields().forEach((key, value) -> fields.put(key, contract(value)));
    Map<String, Object> result = new LinkedHashMap<>();
    result.put("kind", type.kind().name());
    result.put("nullable", Boolean.toString(type.nullable()));
    result.put("fields", fields);
    result.put("required", type.required().stream().sorted().toList());
    if (type.item() != null) result.put("item", contract(type.item()));
    result.put("choices", type.choices());
    if (type.minimum() != null) result.put("minimum", type.minimum());
    if (type.maximum() != null) result.put("maximum", type.maximum());
    if (type.minLength() != null) result.put("minLength", type.minLength().toString());
    if (type.maxLength() != null) result.put("maxLength", type.maxLength().toString());
    result.put("additionalProperties", Boolean.toString(type.additionalProperties()));
    result.put("streamable", Boolean.toString(type.streamable()));
    return result;
  }
}
