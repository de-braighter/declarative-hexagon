package cloud.debraighter.hexagon.examples;

import cloud.debraighter.hexagon.generator.VersionSource;
import cloud.debraighter.hexagon.rules.VersionedRules;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.*;

class VersionPinTest {
  @TempDir Path directory;

  @Test
  void pinsIncludeReferencedContractsAndSelectOnlyOnePredicate() throws Exception {
    Path rules = Files.writeString(directory.resolve("rules.yaml"), """
        select:
          inputs: {day: integer}
          returns: [V1, V2]
          result: "'V1' if day < 10 else 'V2'"
        V1:
          inputs: {months: api#/components/schemas/Term}
          returns: boolean
          result: months <= 60
        V2:
          inputs: {months: api#/components/schemas/Term}
          guard: false
          returns: boolean
          result: months <= 48
        """);
    Path schema = Files.writeString(directory.resolve("openapi.yaml"), """
        openapi: 3.1.0
        info: {title: Contract, version: "1"}
        paths: {}
        components:
          schemas:
            Term: {type: integer, minimum: 1, maximum: 60}
        """);
    Map<String, Path> schemas = Map.of("api", schema);
    Path pins = directory.resolve("pins.json");
    RuleExampleData.JSON.writeValue(pins.toFile(), VersionedRules.fingerprints(rules, schemas));
    VersionedRules release = VersionedRules.load(rules, pins, schemas);
    var selector = release.selector("select");
    Map<String, Object> request = Map.of("day", 9, "months", 60);
    assertEquals("V1", selector.run(request).get("version"));
    assertEquals(true, selector.run(request).get("allowed"));
    assertThrows(IllegalArgumentException.class, () -> selector.run(Map.of("day", 10, "months", 60)));

    Path sources = directory.resolve("generated");
    VersionSource.write(selector, "example.versions", "Decision", sources);
    try (var isolated = GeneratedRules.compile(sources, directory)) {
      Class<?> generated = isolated.loadClass("example.versions.Decision");
      assertEquals(GeneratedRules.canonical(selector.run(request)),
          GeneratedRules.canonical(GeneratedRules.invoke(generated, request)));
    }

    Map<String, String> changed = new LinkedHashMap<>(release.documents());
    changed.compute("schema:api", (key, text) -> text.replace("title: Contract", "title: Agreement"));
    VersionedRules renamed = VersionedRules.load(changed);
    assertEquals(release.pins(), renamed.pins());
    assertNotEquals(release.release(), renamed.release());
    changed.compute("schema:api", (key, text) -> text.replace("maximum: 60", "maximum: 61"));
    assertThrows(IllegalArgumentException.class, () -> VersionedRules.load(changed));
    assertEquals(selector.run(request), VersionedRules.load(release.documents()).selector("select").run(request));
  }

  @Test
  void selectorsRequireVerifiedVersionsWithTheSameInputContract() throws Exception {
    Path rules = Files.writeString(directory.resolve("rules.yaml"), """
        select:
          inputs: {}
          returns: [V1, V2]
          result: "'V1'"
        V1:
          inputs: {months: integer}
          returns: boolean
          result: months <= 60
        V2:
          inputs: {months: number}
          returns: boolean
          result: months <= 48
        """);
    Map<String, String> candidates = VersionedRules.fingerprints(rules, Map.of());
    Path pins = directory.resolve("pins.json");
    RuleExampleData.JSON.writeValue(pins.toFile(), Map.of("V1", candidates.get("V1")));
    assertThrows(IllegalArgumentException.class, () -> VersionedRules.load(rules, pins, Map.of()).selector("select"));
    RuleExampleData.JSON.writeValue(pins.toFile(), candidates);
    assertThrows(IllegalArgumentException.class, () -> VersionedRules.load(rules, pins, Map.of()).selector("select"));
  }

  @Test
  void successorMustRetainIndependentlyTrustedPredecessorPins() throws Exception {
    Path rules = Files.writeString(directory.resolve("rules.yaml"), """
        V1:
          inputs: {months: integer}
          returns: boolean
          result: months <= 60
        """);
    Path pins = directory.resolve("pins.json");
    RuleExampleData.JSON.writeValue(pins.toFile(), VersionedRules.fingerprints(rules, Map.of()));
    VersionedRules predecessor = VersionedRules.load(rules, pins, Map.of());

    Files.writeString(rules, Files.readString(rules) + """
        V2:
          inputs: {months: integer}
          returns: boolean
          result: months <= 48
        """);
    RuleExampleData.JSON.writeValue(pins.toFile(), VersionedRules.fingerprints(rules, Map.of()));
    VersionedRules successor = VersionedRules.load(rules, pins, Map.of(), predecessor.pins());
    assertEquals(2, successor.pins().size());

    // A coordinated replacement of the source and its local pin looks valid in isolation.
    Files.writeString(rules, Files.readString(rules).replace("months <= 60", "months <= 72"));
    RuleExampleData.JSON.writeValue(pins.toFile(), VersionedRules.fingerprints(rules, Map.of()));
    VersionedRules replacement = VersionedRules.load(rules, pins, Map.of());
    assertNotEquals(predecessor.pins().get("V1"), replacement.pins().get("V1"));
    assertThrows(IllegalArgumentException.class,
        () -> VersionedRules.load(rules, pins, Map.of(), predecessor.pins()));
    assertThrows(IllegalArgumentException.class,
        () -> VersionedRules.load(replacement.documents(), predecessor.pins()));

    // Removal is a prohibited transition even when the successor pins agree with its own sources.
    Files.writeString(rules, Files.readString(rules).substring(Files.readString(rules).indexOf("V2:")));
    RuleExampleData.JSON.writeValue(pins.toFile(), VersionedRules.fingerprints(rules, Map.of()));
    assertThrows(IllegalArgumentException.class,
        () -> VersionedRules.load(rules, pins, Map.of(), predecessor.pins()));
  }
}
