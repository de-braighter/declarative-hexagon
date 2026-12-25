package cloud.debraighter.hexagon.documents;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

/**
 * The shared pages of conformance/documents, which every implementation writes alike, sign for sign. The
 * implementation for Node.js writes the files; this one did not, so they judge it. A page is written from the model
 * that cases.json holds, and for a case of the core also from the model that this implementation builds.
 */
class HtmlCasesTest {
  private static final ObjectMapper JSON = new ObjectMapper();
  private static final Path HOME = Path.of("../../conformance/documents");
  private static final int PAGES = 57;
  private static final int CORE_PAGES = 43;
  private static final int MODEL_CASES = 59;

  private static <T> T read(String file, TypeReference<T> as) throws IOException {
    return JSON.readValue(HOME.resolve(file).toFile(), as);
  }

  private static List<Map<String, Object>> cases(String file) throws IOException {
    return read(file, new TypeReference<>() {});
  }

  private static Map<String, Map<String, Object>> modelCasesByName() throws IOException {
    return cases("cases.json").stream().collect(Collectors.toMap(one -> (String) one.get("name"), one -> one));
  }

  @SuppressWarnings("unchecked") // the cases hold objects where the model does
  private static Map<String, Object> object(Object value) {
    return value == null ? Map.of() : (Map<String, Object>) value;
  }

  private static Map<String, Object> built(Map<String, Object> input) {
    Map<String, Object> images = object(input.get("images"));
    Function<String, byte[]> image = path -> Base64.getDecoder().decode((String) images.get(path));
    return Documents.model(input.get("definition"), input.get("data") == null ? null : object(input.get("data")), input.get("theme"), image);
  }

  /** The page of the model, or the refusal, as the case holds one of the two. */
  private static void answers(Map<String, Object> expected, Map<String, Object> model) {
    if (expected.containsKey("error")) {
      assertEquals(expected.get("error"), assertThrows(IllegalArgumentException.class, () -> HtmlPage.of(model)).getMessage());
    } else {
      assertEquals(expected.get("html"), HtmlPage.of(model));
    }
  }

  @TestFactory
  Stream<DynamicTest> writesThePageOfEveryModelOfTheCases() throws IOException {
    Map<String, Map<String, Object>> inputs = modelCasesByName();
    return cases("html-cases.json").stream().map(page -> DynamicTest.dynamicTest((String) page.get("name"),
        () -> answers(page, object(inputs.get(page.get("name")).get("model")))));
  }

  @TestFactory
  Stream<DynamicTest> writesThePageOfEveryModelItBuilds() throws IOException {
    Map<String, Map<String, Object>> inputs = modelCasesByName();
    return cases("html-cases.json").stream().filter(page -> Boolean.TRUE.equals(inputs.get(page.get("name")).get("core")))
        .map(page -> DynamicTest.dynamicTest((String) page.get("name"), () -> answers(page, built(inputs.get(page.get("name"))))));
  }

  /** The base model with the change of a case: its theme, its page and its margin member by member, any other member whole. */
  private static Map<String, Object> changed(Map<String, Object> base, Map<String, Object> change) {
    Map<String, Object> model = new LinkedHashMap<>(base);
    change.forEach((name, member) -> { if (!List.of("name", "theme", "page", "margin").contains(name)) model.put(name, member); });
    Map<String, Object> theme = new LinkedHashMap<>(object(base.get("theme")));
    theme.putAll(object(change.get("theme")));
    Map<String, Object> page = new LinkedHashMap<>(object(base.get("page")));
    page.putAll(object(change.get("page")));
    Map<String, Object> margin = new LinkedHashMap<>(object(object(base.get("page")).get("margin")));
    margin.putAll(object(change.get("margin")));
    page.put("margin", margin);
    model.put("theme", theme);
    model.put("page", page);
    return model;
  }

  @TestFactory
  Stream<DynamicTest> answersEveryModelMadeByHandAsTheCaseSays() throws IOException {
    Map<String, Object> inputs = read("html-model-inputs.json", new TypeReference<>() {});
    Map<String, Map<String, Object>> expected = cases("html-model-cases.json").stream()
        .collect(Collectors.toMap(one -> (String) one.get("name"), one -> one));
    List<Object> listed = HtmlText.list(inputs.get("cases"));
    return listed.stream().map(HtmlCasesTest::object).map(change -> DynamicTest.dynamicTest((String) change.get("name"),
        () -> answers(expected.get(change.get("name")), changed(object(inputs.get("base")), change))));
  }

  /** A paragraph inside rows that lie in one another. */
  private static Map<String, Object> nested(int rows) {
    if (rows == 0) return Map.of("kind", "paragraph", "runs", List.of(Map.of("text", "x")));
    return Map.of("kind", "row", "cells", List.of(Map.of("share", 1, "blocks", List.of(nested(rows - 1)))));
  }

  /** The same bound as in Node.js, so a model is refused by words and not by the end of the stack. */
  @Test
  void refusesRowsThatLieTooDeepInOneAnother() throws IOException {
    Map<String, Object> inputs = read("html-model-inputs.json", new TypeReference<>() {});
    Map<String, Object> base = object(inputs.get("base"));
    assertTrue(HtmlPage.of(changed(base, Map.of("blocks", List.of(nested(100))))).contains("<p>x</p>"));
    Map<String, Object> tooDeep = changed(base, Map.of("blocks", List.of(nested(130))));
    assertEquals("the model of a document: nested too deep", assertThrows(IllegalArgumentException.class, () -> HtmlPage.of(tooDeep)).getMessage());
  }

  @Test
  void noCaseIsLost() throws IOException {
    Map<String, Map<String, Object>> inputs = modelCasesByName();
    List<Map<String, Object>> pages = cases("html-cases.json");
    assertEquals(PAGES, pages.size());
    assertEquals(CORE_PAGES, pages.stream().filter(page -> Boolean.TRUE.equals(inputs.get(page.get("name")).get("core"))).count());
    assertEquals(MODEL_CASES, cases("html-model-cases.json").size());
  }
}
