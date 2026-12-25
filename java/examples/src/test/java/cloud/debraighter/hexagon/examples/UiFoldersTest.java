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
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

/**
 * The shared cases of another page: every build must take the same files of a folder, with the same types, or refuse
 * the folder with the same words. A case names each entry of the folder: a text, bytes in hex, a link or a folder.
 * With -Dconformance.write=true the test writes the answers instead, for a person to review.
 */
class UiFoldersTest {
  private static final Path ROOT = Path.of("../..").toAbsolutePath().normalize();
  private static final Path CASES = ROOT.resolve("conformance/ui");
  private static final ObjectMapper JSON = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT);
  private static final boolean WRITE = Boolean.getBoolean("conformance.write");
  /** The folder of a case stands as this in a problem, since its place differs per run. */
  private static final String FOLDER = "<folder>";
  /** The folder around it, beside which a case may give another path. */
  private static final String AROUND = "<around>";

  @TestFactory
  Stream<DynamicTest> everyBuildTakesTheFilesOfAFolderAlike() throws IOException {
    List<JsonNode> cases = new ArrayList<>();
    JSON.readTree(CASES.resolve("folders.json").toFile()).path("cases").forEach(cases::add);
    return cases.stream().map(testCase -> dynamicTest(testCase.path("name").asText(), () -> judge(testCase)));
  }

  private static void judge(JsonNode testCase) throws Exception {
    String name = testCase.path("name").asText();
    Path around = aroundOf(testCase.path("files"));
    // The folder as the start is given it, which every problem repeats as Path writes it.
    Path folder = Path.of(around + "/" + testCase.path("given").asText("page"));
    ObjectNode answer = JSON.createObjectNode();
    try {
      Pages pages = UiPages.pages(folder);
      List<String> problems = new ArrayList<>();
      Map<String, Pages.File> files = pages.files(Declarations.read(ROOT.resolve("example/tasks/weave.yaml")), problems);
      Map<String, Map<String, String>> drawn = new TreeMap<>();
      files.forEach((path, file) -> {
        if (file != Pages.PERSON && !path.equals("/ui/app.json")) drawn.put(path, Map.of("type", file.contentType(), "sha256", sha256Of(file.content())));
      });
      answer.set("files", JSON.valueToTree(drawn));
    } catch (IllegalArgumentException refused) {
      answer.put("problem", refused.getMessage().replace(around.resolve("page").toString(), FOLDER).replace(around.toString(), AROUND));
    }
    Path answerFile = CASES.resolve("answers/folder-" + name + ".json");
    if (WRITE) {
      Files.writeString(answerFile, JSON.writeValueAsString(answer) + "\n");
      return;
    }
    assertEquals(JSON.readTree(answerFile.toFile()), answer, name);
  }

  /** A folder that holds a folder `page` with the entries of the case, a file `outside.txt` and a folder `elsewhere`. */
  private static Path aroundOf(JsonNode entries) throws IOException {
    Path around = Files.createTempDirectory("ui-folder");
    Files.writeString(around.resolve("outside.txt"), "outside");
    Files.createDirectories(around.resolve("elsewhere"));
    Path folder = Files.createDirectories(around.resolve("page"));
    for (JsonNode entry : entries) {
      Path path = folder.resolve(entry.path("name").asText());
      Files.createDirectories(path.getParent());
      if (entry.has("folder")) Files.createDirectories(path);
      else if (entry.has("link")) Files.createSymbolicLink(path, Path.of(entry.path("link").asText()));
      else if (entry.has("hex")) Files.write(path, HexFormat.of().parseHex(entry.path("hex").asText()));
      else Files.write(path, entry.path("text").asText().getBytes(StandardCharsets.UTF_8));
    }
    return around;
  }

  private static String sha256Of(byte[] content) {
    try {
      return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }
}
