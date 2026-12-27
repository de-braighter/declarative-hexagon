package cloud.debraighter.hexagon.documents;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import javax.xml.parsers.DocumentBuilderFactory;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

/**
 * The shared files of Word and Excel of conformance/documents: each part that a file shows has the digest that the
 * implementation for Node.js wrote. With -Doffice.parts=folder the test writes the parts there, one element to a line, as
 * {@code npm run cases -w documents-office -- folder} does, so that a digest that differs can be read.
 */
class OfficeCasesTest {
  private static final ObjectMapper JSON = new ObjectMapper();
  private static final Path HOME = Path.of("../../conformance/documents");
  private static final int CASES = 57;

  private static List<Map<String, Object>> cases(String file) throws IOException {
    return JSON.readValue(HOME.resolve(file).toFile(), new TypeReference<>() {});
  }

  private static Map<String, Map<String, Object>> modelsByName() throws IOException {
    return cases("cases.json").stream().filter(one -> one.containsKey("model"))
        .collect(Collectors.toMap(one -> (String) one.get("name"), one -> HtmlText.object(one.get("model"))));
  }

  private static void show(String name, Map<String, String> parts) throws IOException {
    String folder = System.getProperty("office.parts");
    if (folder == null) return;
    Files.createDirectories(Path.of(folder, name));
    for (Map.Entry<String, String> part : parts.entrySet()) Files.writeString(Path.of(folder, name, part.getKey()), part.getValue().replace("><", ">\n<"));
  }

  private static void holds(String name, Object expected, Map<String, Object> model, Function<Map<String, Object>, byte[]> writer, Function<OfficeParts, Map<String, String>> read) throws IOException {
    if (HtmlText.object(expected).get("error") instanceof String refusal) {
      assertEquals(refusal, assertThrows(IllegalArgumentException.class, () -> writer.apply(model)).getMessage());
      return;
    }
    OfficeParts file = new OfficeParts(writer.apply(model));
    Map<String, String> parts = read.apply(file);
    show(name, parts);
    Map<String, String> digests = new LinkedHashMap<>();
    parts.forEach((part, xml) -> digests.put(part, OfficeParts.digest(xml.getBytes(StandardCharsets.UTF_8))));
    assertEquals(expected, digests);
    for (Map.Entry<String, byte[]> part : file.files.entrySet()) readsAsXml(part.getKey(), part.getValue());
  }

  private static void readsAsXml(String name, byte[] content) {
    if (!name.endsWith(".xml") && !name.endsWith(".rels")) return;
    try {
      DocumentBuilderFactory.newDefaultNSInstance().newDocumentBuilder().parse(new ByteArrayInputStream(content));
    } catch (Exception e) {
      throw new AssertionError(name + " is no XML", e);
    }
  }

  @TestFactory
  Stream<DynamicTest> writesTheFilesOfEveryModelOfTheCases() throws IOException {
    Map<String, Map<String, Object>> models = modelsByName();
    List<Map<String, Object>> cases = cases("office-cases.json");
    assertEquals(CASES, cases.size());
    return cases.stream().flatMap(one -> {
      String name = (String) one.get("name");
      return Stream.of(
          DynamicTest.dynamicTest(name + " in Word", () -> holds(name, one.get("word"), models.get(name), WordFile::of, OfficeParts::ofWord)),
          DynamicTest.dynamicTest(name + " in Excel", () -> holds(name, one.get("excel"), models.get(name), ExcelFile::of, OfficeParts::ofExcel)));
    });
  }

  @Test
  void writesTheSameBytesAgain() throws IOException {
    Map<String, Object> invoice = modelsByName().get("example-invoice");
    assertArrayEquals(WordFile.of(invoice), WordFile.of(invoice));
    assertArrayEquals(ExcelFile.of(invoice), ExcelFile.of(invoice));
  }
}
