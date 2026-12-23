package cloud.debraighter.hexagon.examples;

import cloud.debraighter.hexagon.Weaver;
import cloud.debraighter.hexagon.generator.Generator;
import cloud.debraighter.hexagon.rules.DecisionArchive;
import cloud.debraighter.hexagon.rules.Kernel;
import cloud.debraighter.hexagon.rules.RuleOutput;
import cloud.debraighter.hexagon.rules.VersionedReplay;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.junit.jupiter.api.parallel.Resources;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static cloud.debraighter.hexagon.examples.RuleExampleData.JSON;
import static org.junit.jupiter.api.Assertions.*;

@ResourceLock(Resources.SYSTEM_PROPERTIES)
class VersionedRenewalTest {
  private static final Path EXAMPLE = Path.of("../../example/versioned-renewal");
  @TempDir Path directory;

  @ParameterizedTest
  @ValueSource(strings = {"runtime", "slim", "readable"})
  void versionsAndArchivedDecisionsSurviveCalendarChanges(String mode) throws Exception {
    String database = "jdbc:h2:mem:versions-" + UUID.randomUUID() + ";DB_CLOSE_DELAY=-1";
    String weave = Files.readString(EXAMPLE.resolve("weave.yaml"));
    String rules = Files.readString(EXAMPLE.resolve("rules.yaml"));
    Path archivePath = directory.resolve("history");
    String prior = System.getProperty("hexagon.archive.dir");
    System.setProperty("hexagon.archive.dir", archivePath.toString());
    try {
      List<String> historical = new ArrayList<>();
      try (var app = start(mode, "original", weave, rules, database)) {
        for (int i = 0; i < 4; i++) {
          JsonNode created = expect(app.http(), "POST", "/contracts", proposal(60, 0)
              .put("agreedVersion", "V3").put("lastRelease", "forged"), 201);
          assertVersion(created, 60, 0, "V1");
          historical.add("/contracts/" + created.required("id").asText());
        }
        expect(app.http(), "POST", "/contracts", proposal(61, 0), 422);
      }

      String day199 = weave.replace("day: 99", "day: 199");
      String v2;
      String originalRelease, originalEvidence;
      try (var app = start(mode, "day199", day199, rules, database)) {
        var record = expect(app.http(), "POST", "/contracts", proposal(48, 1), 201);
        assertVersion(record, 48, 1, "V2");
        v2 = "/contracts/" + record.required("id").asText();
        originalRelease = record.required("lastRelease").asText();
        originalEvidence = record.required("lastEvidence").asText();
        expect(app.http(), "POST", "/contracts", proposal(49, 0), 422);
      }

      String day200 = weave.replace("day: 99", "day: 200");
      try (var app = start(mode, "renew", day200, rules, database)) {
        Http http = app.http();
        String path = historical.get(1);
        var before = read(http, path);
        expect(http, "PUT", path, proposal(60, 0), 422);
        expect(http, "PUT", path, proposal(48, 1), 422);
        assertEquals(before, read(http, path));
        assertVersion(expect(http, "PUT", path, proposal(47, 1), 200), 47, 1, "V3");
      }

      String term = day200.replace("operation: Renew", "operation: Amend");
      try (var app = start(mode, "term", term, rules, database)) {
        Http http = app.http();
        String path = historical.get(0);
        assertVersion(expect(http, "PUT", path, proposal(60, 0).put("title", "Renamed"), 200), 60, 0, "V1");
        var before = read(http, path);
        expect(http, "PUT", path, proposal(54, 0), 422);
        assertEquals(before, read(http, path));
        assertVersion(expect(http, "PUT", path, proposal(47, 1), 200), 47, 1, "V3");
      }

      // The same V3 approval may retain the original agreement version through the output mapping.
      int last = term.lastIndexOf("agreedVersion: version");
      String retain = term.substring(0, last) + term.substring(last).replaceFirst("agreedVersion: version", "agreedVersion: facts.agreedVersion");
      try (var app = start(mode, "retain", retain, rules, database)) {
        assertVersion(expect(app.http(), "PUT", historical.get(3), proposal(47, 1), 200), 47, 1, "V1");
      }

      try (var app = start(mode, "agreement", term.replace("protection: Term", "protection: Agreement"), rules, database)) {
        Http http = app.http();
        assertVersion(expect(http, "PUT", historical.get(2), proposal(54, 0), 200), 54, 0, "V1");
        expect(http, "PUT", historical.get(0), proposal(48, 1), 422);
        assertVersion(expect(http, "PUT", historical.get(3), proposal(48, 1), 200), 48, 1, "V1");
        assertVersion(expect(http, "PUT", v2, proposal(48, 1), 200), 48, 1, "V2");
      }

      // Correcting the effective day changes the outcome for the original proposal without changing any pin.
      try (var app = start(mode, "corrected", day199, rules.replace("x < 200", "x < 190"), database)) {
        expect(app.http(), "POST", "/contracts", proposal(48, 1), 422);
      }

      DecisionArchive archive = new DecisionArchive(archivePath);
      var original = VersionedReplay.replay(archive, originalEvidence, Set.of(originalRelease));
      assertThrows(IllegalArgumentException.class,
          () -> VersionedReplay.replay(archive, originalEvidence, Set.of()));
      assertTrue(original.allowed());
      assertEquals("V2", original.projected().get("agreedVersion"));
      assertEquals(originalEvidence, original.projected().get("lastEvidence"));
      boolean originalFound = false;
      boolean correctedFound = false;
      for (String id : archive.decisions()) {
        var evidence = archive.read(id);
        var replay = VersionedReplay.replay(archive, id);
        if (evidence.selector().equals("newAgreement")
            && Kernel.number("199").equals(evidence.facts().get("day"))
            && Kernel.number("48").equals(evidence.facts().get("months"))
            && Kernel.number("1").equals(evidence.facts().get("pause"))) {
          if (evidence.release().equals(originalRelease)) {
            assertTrue(replay.allowed());
            assertEquals("V2", replay.projected().get("agreedVersion"));
            originalFound = true;
          } else {
            assertFalse(replay.allowed());
            assertEquals("V3", RuleOutput.select(replay.result(), "version"));
            correctedFound = true;
          }
        }
      }
      assertTrue(originalFound && correctedFound, "Both releases must be retained and replayable");
      Files.writeString(archivePath.resolve("decisions").resolve(originalEvidence), "altered test evidence");
      assertThrows(java.io.IOException.class, () -> VersionedReplay.replay(archive, originalEvidence));
    } finally {
      if (prior == null) System.clearProperty("hexagon.archive.dir"); else System.setProperty("hexagon.archive.dir", prior);
    }
  }

  @Test
  void changedVersionCannotStartAnApplication() throws Exception {
    Path file = fixture("invalid", Files.readString(EXAMPLE.resolve("weave.yaml")),
        Files.readString(EXAMPLE.resolve("rules.yaml")).replace("months <= 60", "months <= 59"));
    assertThrows(IllegalArgumentException.class, () -> Weaver.weave(file,
        RenewalApplication.registry("jdbc:h2:mem:invalid-version")));
    for (boolean slim : List.of(false, true)) {
      assertThrows(IllegalArgumentException.class,
          () -> Generator.generate(slim, file, "org.example.invalid", file.resolveSibling(slim ? "slim" : "readable")));
    }
  }

  private RenewalApplication start(String mode, String name, String weave, String rules, String database) throws Exception {
    Path file = fixture(name, weave, rules);
    return RenewalApplication.start(mode, file, database, file.resolveSibling(name + "app"));
  }

  private Path fixture(String name, String weave, String rules) throws Exception {
    Path folder = Files.createDirectory(directory.resolve(name));
    Files.copy(EXAMPLE.resolve("openapi.yaml"), folder.resolve("openapi.yaml"));
    Files.copy(EXAMPLE.resolve("pins.json"), folder.resolve("pins.json"));
    Files.writeString(folder.resolve("rules.yaml"), rules);
    return Files.writeString(folder.resolve("weave.yaml"), weave);
  }

  private static ObjectNode proposal(int months, int pause) {
    return JSON.createObjectNode().put("title", "Support").put("months", months).put("pause", pause);
  }

  private static JsonNode read(Http http, String path) throws Exception {
    return expect(http, "GET", path, null, 200);
  }

  private static JsonNode expect(Http http, String method, String path, JsonNode body, int status) throws Exception {
    var response = http.send(method, path, body);
    assertEquals(status, response.status(), () -> method + " " + path + ": " + response.body());
    return response.body();
  }

  private static void assertVersion(JsonNode record, int months, int pause, String version) {
    assertEquals(months, record.required("months").asInt());
    assertEquals(pause, record.required("pause").asInt());
    assertEquals(version, record.required("agreedVersion").asText());
    assertTrue(record.required("lastRelease").asText().matches("[0-9a-f]{64}"));
    assertTrue(record.required("lastEvidence").asText().matches("[0-9a-f]{64}"));
  }
}
