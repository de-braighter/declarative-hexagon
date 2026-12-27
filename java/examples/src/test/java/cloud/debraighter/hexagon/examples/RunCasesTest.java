package cloud.debraighter.hexagon.examples;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.DynamicTest.dynamicTest;

import cloud.debraighter.hexagon.start.Manifest;
import cloud.debraighter.hexagon.start.RunSettings;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;
import org.junit.jupiter.api.io.TempDir;

/** The shared cases of conformance/running, which the Node.js build reads too. */
class RunCasesTest {
  private static final Path CASES = Path.of("..", "..", "conformance", "running");
  private static final ObjectMapper JSON = new ObjectMapper();

  @TempDir
  Path folder;

  /** Asks this build about the input of a case. */
  private interface Asked {
    JsonNode answer(JsonNode input) throws IOException;
  }

  @TestFactory
  Stream<DynamicTest> readsTheManifestOfEachCase() throws IOException {
    return cases("manifests.json", this::manifest);
  }

  @TestFactory
  Stream<DynamicTest> readsTheEnvironmentOfEachCase() throws IOException {
    return cases("environments.json", this::settings);
  }

  private static Stream<DynamicTest> cases(String file, Asked asked) throws IOException {
    JsonNode cases = JSON.readTree(CASES.resolve(file).toFile()).path("cases");
    return StreamSupport.stream(cases.spliterator(), false).map(one -> dynamicTest(one.path("name").asText(),
        () -> assertEquals(one.path("answer"), asked.answer(one.path("input")))));
  }

  private JsonNode manifest(JsonNode input) throws IOException {
    Path file = Files.writeString(folder.resolve("package.yaml"), input.path("manifest").asText());
    List<String> problems = new ArrayList<>();
    Manifest manifest = Manifest.read(file, input.path("build").asText(), problems);
    return answer("manifest", manifest == null ? null : JSON.valueToTree(manifest), problems);
  }

  private JsonNode settings(JsonNode input) throws IOException {
    Files.writeString(folder.resolve("password"), "pass word\n");
    Map<String, String> environment = new HashMap<>();
    input.path("environment").properties().forEach(variable ->
        environment.put(variable.getKey(), variable.getValue().asText().replace("{folder}", folder.toString())));
    List<String> problems = new ArrayList<>();
    RunSettings settings = RunSettings.of(environment, problems);
    if (settings == null) return answer("settings", null, problems);
    ObjectNode found = JSON.valueToTree(settings);
    List.of("healthPort", "publicAddress", "maxRequestBytes").stream().filter(name -> found.path(name).isNull()).forEach(found::remove);
    return answer("settings", found, problems);
  }

  private static JsonNode answer(String name, JsonNode found, List<String> problems) throws IOException {
    ObjectNode answer = JSON.createObjectNode();
    if (problems.isEmpty()) answer.set(name, found);
    else answer.set("problems", JSON.valueToTree(problems));
    // Numbers of the same value are equal once both sides were read from a text.
    return JSON.readTree(answer.toString());
  }
}
