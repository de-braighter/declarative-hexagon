package cloud.debraighter.hexagon.examples;

import cloud.debraighter.hexagon.rules.*;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.*;
import java.nio.file.*;
import java.util.*;

/**
 * Writes the answers that Java is the oracle of in COMPOSITIONS.md: composition-renewal.jsonl, for each renewal fact
 * and each composition of the example, and the answers of composition-types.jsonl. Run its main from
 * java/spring-examples with the test classpath; no test runs it.
 */
public class WriteCompositionAnswers {
  static final ObjectMapper JSON = new ObjectMapper().enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
      .enable(DeserializationFeature.USE_BIG_INTEGER_FOR_INTS);
  static final TypeReference<LinkedHashMap<String, Object>> FACTS = new TypeReference<>() {};

  static Object canonical(Object v) {
    if (v == null || v instanceof Boolean || v instanceof String) return v;
    if (v instanceof Kernel.Rational) return Map.of("$number", v.toString());
    if (v instanceof List<?> l) return l.stream().map(WriteCompositionAnswers::canonical).toList();
    Map<String, Object> m = new LinkedHashMap<>();
    ((Map<?, ?>) v).forEach((k, x) -> m.put((String) k, canonical(x)));
    return m;
  }

  public static void main(String[] a) throws Exception {
    Path dir = Files.createTempDirectory("cr");
    writeTypes(dir);
    var paths = RuleExampleData.libraries(dir);
    Path document = Path.of("../../example/renewal/compositions.yaml");
    Map<String, Map<String, RuleComposition>> graphs = new LinkedHashMap<>();
    for (String policy : List.of("renewal", "renewal15", "renewal20")) {
      graphs.put(policy, RuleComposition.compile(document, RuleCompiler.compile(paths.get(policy), RuleExampleData.schemas())));
    }
    StringBuilder out = new StringBuilder();
    int index = 0, line = 0;
    for (String text : Files.readAllLines(RuleExampleData.FIXTURES.resolve("cases.jsonl"))) {
      JsonNode row = JSON.readTree(text);
      String policy = row.required("library").asText();
      if (!graphs.containsKey(policy)) continue;
      LinkedHashMap<String, Object> base = JSON.convertValue(row.required("facts"), FACTS);
      for (var entry : graphs.get(policy).entrySet()) {
        Map<String, Object> facts = new LinkedHashMap<>();
        for (String name : entry.getValue().inputs().keySet()) {
          facts.put(name, switch (name) {
            case "signed" -> line % 3 != 0;
            case "previousCapCents" -> List.of(10000, 9000, 8500, 8000).get(line % 4);
            case "manual" -> line % 5 == 0;
            default -> base.get(name);
          });
        }
        ObjectNode result = JSON.createObjectNode();
        result.put("id", String.format("n%04d", index++));
        result.put("library", policy);
        result.put("composition", entry.getKey());
        result.set("facts", JSON.valueToTree(facts));
        try {
          result.set("expected", JSON.valueToTree(canonical(entry.getValue().run(facts))));
        } catch (IllegalArgumentException refused) {
          result.put("invalid", "evaluate");
        }
        out.append(JSON.writeValueAsString(result)).append('\n');
      }
      line++;
    }
    Files.writeString(RuleExampleData.FIXTURES.resolve("composition-renewal.jsonl"), out);
    System.out.println(index + " lines from " + line + " facts");
  }

  /** Answers each question of composition-types.jsonl by the interpreter, at compile or at evaluate. */
  static void writeTypes(Path dir) throws Exception {
    Path file = RuleExampleData.FIXTURES.resolve("composition-types.jsonl");
    StringBuilder out = new StringBuilder();
    for (String text : Files.readAllLines(file)) {
      ObjectNode row = (ObjectNode) JSON.readTree(text);
      row.remove("expected");
      row.remove("invalid");
      Path own = Files.createDirectories(dir.resolve(row.required("id").asText()));
      Map<String, Path> schemas = new LinkedHashMap<>();
      for (var entry : row.required("schemas").properties()) {
        schemas.put(entry.getKey(), Files.writeString(own.resolve(entry.getKey() + ".yaml"), entry.getValue().asText()));
      }
      RuleComposition composition;
      try {
        var library = RuleCompiler.compile(Files.writeString(own.resolve("rules.yaml"), row.required("rules").asText()), schemas);
        composition = RuleComposition.compile(Files.writeString(own.resolve("compositions.yaml"),
            row.required("compositions").asText()), library).get(row.required("composition").asText());
      } catch (IllegalArgumentException refused) {
        row.put("invalid", "compile");
        out.append(JSON.writeValueAsString(row)).append('\n');
        continue;
      }
      try {
        row.set("expected", JSON.valueToTree(canonical(composition.run(JSON.convertValue(row.required("facts"), FACTS)))));
      } catch (IllegalArgumentException refused) {
        row.put("invalid", "evaluate");
      }
      out.append(JSON.writeValueAsString(row)).append('\n');
    }
    Files.writeString(file, out);
  }
}
