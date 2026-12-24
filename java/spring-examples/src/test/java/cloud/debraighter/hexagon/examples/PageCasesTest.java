package cloud.debraighter.hexagon.examples;

import cloud.debraighter.hexagon.generator.RuleSource;
import cloud.debraighter.hexagon.rules.Kernel;
import cloud.debraighter.hexagon.rules.RuleCompiler;
import com.fasterxml.jackson.databind.JsonNode;
import java.lang.reflect.InvocationTargetException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static cloud.debraighter.hexagon.examples.GeneratedRules.*;
import static cloud.debraighter.hexagon.examples.RuleExampleData.*;
import static org.junit.jupiter.api.Assertions.assertEquals;

/** The shared cases of folds over pages and their checkpoints, which Node answers too, on both Java paths. */
class PageCasesTest {
  private static final String PACKAGE = "generated.pages";
  private static final int SHARED_PAGES = 156;
  @TempDir Path directory;

  private record Line(JsonNode row, Map<String, Kernel.Plan> plans, Map<String, String> classes) {}

  /** One way to answer the calls of a line: the interpreter's plan, or the generated class. */
  private interface Answerer {
    Object batches(String rule, List<Map<String, Object>> pages) throws Exception;
    String advance(String rule, String checkpoint, Map<String, Object> page) throws Exception;
    Object finish(String rule, String checkpoint) throws Exception;
  }

  @Test
  void bothPathsAnswerThePagesAsNodeDoes() throws Exception {
    List<String> lines = Files.readAllLines(FIXTURES.resolve("pages.jsonl"));
    assertEquals(SHARED_PAGES, lines.size());
    Path sources = Files.createDirectories(directory.resolve("sources"));
    Map<String, Map<String, Kernel.Plan>> libraries = new LinkedHashMap<>();
    for (String name : List.of("collections", "operations")) {
      libraries.put(name, RuleCompiler.compile(FIXTURES.resolve(name + ".yaml"), schemas()));
    }
    List<Line> cases = new ArrayList<>();
    for (String text : lines) cases.add(lineOf(JSON.readTree(text), libraries, sources));
    try (var loader = compile(sources, directory)) {
      List<String> differences = new ArrayList<>();
      for (Line line : cases) {
        differences.addAll(differencesOf(line, interpreter(line)));
        differences.addAll(differencesOf(line, generated(line, loader)));
      }
      assertEquals(List.of(), differences, differences.size() + " differences");
    }
  }

  private Line lineOf(JsonNode row, Map<String, Map<String, Kernel.Plan>> libraries, Path sources) throws Exception {
    String id = row.required("id").asText();
    Map<String, Kernel.Plan> plans;
    if (row.has("library")) {
      plans = libraries.get(row.required("library").asText());
    } else {
      Path own = Files.createDirectories(directory.resolve("documents").resolve(id));
      Map<String, Path> schemas = new LinkedHashMap<>();
      for (var entry : row.required("document").required("schemas").properties()) {
        schemas.put(entry.getKey(), Files.writeString(own.resolve(entry.getKey() + ".yaml"), entry.getValue().asText()));
      }
      Path rules = Files.writeString(own.resolve("rules.yaml"), row.required("document").required("text").asText());
      plans = RuleCompiler.compile(rules, schemas);
    }
    Map<String, String> classes = new LinkedHashMap<>();
    for (var plan : plans.entrySet()) {
      String name = id + "_" + plan.getKey();
      RuleSource.write(plan.getValue(), PACKAGE, name, sources);
      classes.put(plan.getKey(), PACKAGE + "." + name);
    }
    return new Line(row, plans, classes);
  }

  private static Answerer interpreter(Line line) {
    return new Answerer() {
      public Object batches(String rule, List<Map<String, Object>> pages) {
        return line.plans().get(rule).batches(pages);
      }

      public String advance(String rule, String checkpoint, Map<String, Object> page) {
        return line.plans().get(rule).advance(checkpoint, page);
      }

      public Object finish(String rule, String checkpoint) {
        return line.plans().get(rule).finishCheckpoint(checkpoint);
      }
    };
  }

  private static Answerer generated(Line line, ClassLoader loader) {
    return new Answerer() {
      private Class<?> classOf(String rule) throws ClassNotFoundException {
        return loader.loadClass(line.classes().get(rule));
      }

      public Object batches(String rule, List<Map<String, Object>> pages) throws Exception {
        return unwrapped(() -> classOf(rule).getMethod("batches", Iterable.class).invoke(null, pages));
      }

      public String advance(String rule, String checkpoint, Map<String, Object> page) throws Exception {
        return (String) unwrapped(() -> classOf(rule).getMethod("advance", String.class, Map.class)
            .invoke(null, checkpoint, page));
      }

      public Object finish(String rule, String checkpoint) throws Exception {
        return unwrapped(() -> classOf(rule).getMethod("finishCheckpoint", String.class).invoke(null, checkpoint));
      }
    };
  }

  private interface Call { Object value() throws Exception; }

  /** A refusal of the generated class reaches the caller as it does from the interpreter. */
  private static Object unwrapped(Call call) throws Exception {
    try {
      return call.value();
    } catch (InvocationTargetException wrapped) {
      if (wrapped.getCause() instanceof Exception cause) throw cause;
      throw wrapped;
    }
  }

  private static List<String> differencesOf(Line line, Answerer path) throws Exception {
    List<String> differences = new ArrayList<>();
    int position = 0;
    for (JsonNode call : line.row().required("calls")) {
      String rule = call.has("rule") ? call.required("rule").asText() : line.row().required("rule").asText();
      String expected = call.has("invalid") ? "invalid at " + call.required("invalid").asText()
          : JSON.writeValueAsString(call.required("expected"));
      String answered = answerOf(path, rule, call);
      if (!expected.equals(answered)) {
        differences.add(line.row().required("id").asText() + " call " + position + ": expected " + expected
            + ", answered " + answered);
      }
      position++;
    }
    return differences;
  }

  private static String answerOf(Answerer path, String rule, JsonNode call) throws Exception {
    JsonNode given = call.get("checkpoint");
    String checkpoint = given == null || given.isNull() ? null : given.asText();
    try {
      return switch (call.required("call").asText()) {
        case "batches" -> {
          List<Map<String, Object>> pages = new ArrayList<>();
          for (JsonNode page : call.required("pages")) pages.add(JSON.convertValue(page, FACTS));
          yield JSON.writeValueAsString(canonical(path.batches(rule, pages)));
        }
        case "advance" -> JSON.writeValueAsString(path.advance(rule, checkpoint, JSON.convertValue(call.required("page"), FACTS)));
        default -> JSON.writeValueAsString(canonical(path.finish(rule, checkpoint)));
      };
    } catch (IllegalArgumentException refusal) {
      return "invalid at evaluate";
    }
  }
}
