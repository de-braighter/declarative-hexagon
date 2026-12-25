package cloud.debraighter.hexagon.examples;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.DynamicTest.dynamicTest;

import cloud.debraighter.hexagon.Declarations;
import cloud.debraighter.hexagon.Pages;
import cloud.debraighter.hexagon.ui.UiPages;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.stream.Stream;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

/**
 * The shared cases of the page: every build must draw the same view of each weave file and its ui.yaml, byte for
 * byte, and find the same problems. A case gives ui.yaml as `ui`, a text, or as `uiHex`, its bytes in hex. With -Dconformance.write=true the test writes the answers instead, for a person
 * to review.
 */
class UiCasesTest {
  private static final Path ROOT = Path.of("../..").toAbsolutePath().normalize();
  private static final Path CASES = ROOT.resolve("conformance/ui");
  private static final ObjectMapper JSON = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT);
  private static final boolean WRITE = Boolean.getBoolean("conformance.write");
  private static final String VIEW = "/ui/app.json";
  private static final String OWN = "/ui/own/";

  @TestFactory
  Stream<DynamicTest> everyBuildDrawsTheViewAlike() throws IOException {
    List<JsonNode> cases = new ArrayList<>();
    for (String file : List.of("cases.json", "generated.json", "layout.json", "words.json")) {
      if (Files.exists(CASES.resolve(file))) JSON.readTree(CASES.resolve(file).toFile()).path("cases").forEach(cases::add);
    }
    return cases.stream().map(testCase -> dynamicTest(testCase.path("name").asText(), () -> judge(testCase)));
  }

  private static void judge(JsonNode testCase) throws IOException {
    Path weave = weaveOf(testCase.path("input"));
    String name = testCase.path("name").asText();
    Declarations declarations = Declarations.read(weave);
    // A case is about the page, so its weave file and its contract must read without a problem of their own.
    assertEquals(List.of(), declarations.problems(), name);
    List<String> problems = new ArrayList<>();
    Map<String, Pages.File> files = UiPages.pages().files(declarations, problems);
    ObjectNode answer = JSON.createObjectNode();
    answer.set("files", JSON.valueToTree(new TreeSet<>(files.keySet())));
    answer.set("problems", JSON.valueToTree(problems));
    // The files of the application's own are told by their type and size; their bytes are those of the case.
    ObjectNode own = JSON.createObjectNode();
    new TreeSet<>(files.keySet()).stream().filter(path -> path.startsWith(OWN)).forEach(path ->
        own.putObject(path).put("type", files.get(path).contentType()).put("bytes", files.get(path).content().length));
    if (!own.isEmpty()) answer.set("own", own);
    Path answerFile = CASES.resolve("answers/" + name + ".json");
    Path viewFile = CASES.resolve("answers/" + name + ".app.json");
    byte[] view = problems.isEmpty() && files.containsKey(VIEW) ? files.get(VIEW).content() : null;
    if (WRITE) {
      Files.writeString(answerFile, JSON.writeValueAsString(answer) + "\n");
      if (view == null) Files.deleteIfExists(viewFile);
      else Files.write(viewFile, view);
      return;
    }
    assertEquals(JSON.readTree(answerFile.toFile()), answer, name);
    if (view != null) assertEquals(Files.readString(viewFile), new String(view, StandardCharsets.UTF_8), name);
  }

  /** The weave file of a case. With a text of ui.yaml, a copy of its folder that names the file. */
  static Path weaveOf(JsonNode input) throws IOException {
    Path weave = ROOT.resolve(input.path("weave").asText());
    if (!input.has("ui") && !input.has("uiHex")) return weave;
    Path folder = Files.createTempDirectory("ui-case");
    try (Stream<Path> found = Files.list(weave.getParent())) {
      for (Path file : (Iterable<Path>) found::iterator) {
        if (Files.isRegularFile(file)) Files.copy(file, folder.resolve(file.getFileName()));
      }
    }
    // A text that is no UTF-8 is written in hex.
    byte[] ui = input.has("uiHex") ? HexFormat.of().parseHex(input.path("uiHex").asText())
        : input.path("ui").asText().getBytes(StandardCharsets.UTF_8);
    Files.write(folder.resolve("ui.yaml"), ui);
    besides(folder, input);
    Path copy = folder.resolve(weave.getFileName());
    return Files.writeString(copy, "ui: ui.yaml\n" + Files.readString(weave));
  }

  /** The files beside ui.yaml that a case names: texts, bytes in hex, and links to a target. */
  private static void besides(Path folder, JsonNode input) throws IOException {
    for (Map.Entry<String, JsonNode> file : input.path("files").properties()) {
      Files.createDirectories(folder.resolve(file.getKey()).getParent());
      Files.writeString(folder.resolve(file.getKey()), file.getValue().asText());
    }
    for (Map.Entry<String, JsonNode> file : input.path("filesHex").properties()) {
      Files.write(folder.resolve(file.getKey()), HexFormat.of().parseHex(file.getValue().asText()));
    }
    for (Map.Entry<String, JsonNode> link : input.path("links").properties()) {
      Files.createSymbolicLink(folder.resolve(link.getKey()), Path.of(link.getValue().asText()));
    }
  }
}
