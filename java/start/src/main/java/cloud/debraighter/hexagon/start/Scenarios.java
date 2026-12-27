package cloud.debraighter.hexagon.start;

import cloud.debraighter.hexagon.Operation;
import cloud.debraighter.hexagon.Registry;
import cloud.debraighter.hexagon.Resource;
import cloud.debraighter.hexagon.SignIn;
import cloud.debraighter.hexagon.Weaver;
import com.fasterxml.jackson.core.StreamReadFeature;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import com.fasterxml.jackson.dataformat.yaml.YAMLMapper;
import com.networknt.schema.JsonSchemaFactory;
import com.networknt.schema.SpecVersion.VersionFlag;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;

/**
 * What people do with an application, and what must come of it, as a file says. It names no request and
 * no page, so the same file can judge both.
 */
public final class Scenarios {
  /** @param failure what went wrong, or null */
  public record Result(String scenario, String failure) {}

  /**
   * One thing that somebody does.
   *
   * @param as who acts, or null for somebody who is not signed in
   * @param at the path of the resource
   * @param item the name of the item, or null
   * @param with what is entered, never null
   * @param name what the new item is called from now on, or null
   * @param then what the answer holds, or null
   * @param refused the status, or 0 if the step must succeed
   * @param property the property that the refusal is about, or null
   * @param place where the mistake is inside the property, as a JSON pointer, or null
   */
  public record Step(int number, String as, Operation<?, ?> operation, String at, String item, ObjectNode with, String name,
      JsonNode then, int refused, String property, String place) {
    /** What the refusal has to name, as a person reads it. */
    public String about() {
      return place == null ? property : place;
    }

    @Override
    public String toString() {
      return "step " + number + " (" + (as == null ? "somebody" : as) + ": " + operation.segment() + " "
          + (item == null ? at : item) + ")";
    }
  }

  /** How the steps are done: by requests, or on a page. */
  public interface Way {
    /** @param persons who the scenarios speak of */
    SignIn signIn(InventedPersons persons);

    /** Does the steps with an application that nobody has used yet. Returns what went wrong first, or null. */
    String run(Weaver.Application application, List<Step> steps) throws IOException;
  }

  private static final ObjectMapper YAML = YAMLMapper.builder().enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
      .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS).build();

  private final Path file;
  private final JsonNode tree;
  private final InventedPersons persons;

  private Scenarios(Path file, JsonNode tree, InventedPersons persons) {
    this.file = file;
    this.tree = tree;
    this.persons = persons;
  }

  /** Throws if the file does not have the form of its schema. */
  public static Scenarios read(Path file) throws IOException {
    JsonNode tree = YAML.readTree(file.toFile());
    try (InputStream schema = Scenarios.class.getResourceAsStream("/scenarios.schema.json")) {
      throwProblems(file, JsonSchemaFactory.getInstance(VersionFlag.V202012).getSchema(schema).validate(tree).stream()
          .map(Object::toString).sorted().toList());
    }
    return new Scenarios(file, tree,
        tree.has("persons") ? InventedPersons.read(file.resolveSibling(tree.get("persons").asText())) : null);
  }

  /** Runs every scenario by requests. */
  public List<Result> run(Path weaveFile, Function<String, Registry> registry) throws IOException {
    return run(weaveFile, registry, new Requests());
  }

  /** The same for an application that may be made of parts, by requests, see {@link #runParts(Path, Function, Way)}. */
  public List<Result> runParts(Path weaveFile, Function<String, Function<String, Registry>> registries) throws IOException {
    return runParts(weaveFile, registries, new Requests());
  }

  /**
   * Runs every scenario against an application of its own, which keeps its data in memory.
   *
   * @param registry all parts and hooks, with a store that uses the database of the given name
   */
  public List<Result> run(Path weaveFile, Function<String, Registry> registry, Way way) throws IOException {
    return runParts(weaveFile, database -> part -> part.isEmpty() ? registry.apply(database) : null, way);
  }

  /**
   * The same for an application that may be made of parts, each with a registry of its own.
   *
   * @param registries gives the registries of one application, whose stores use the databases of the given name,
   *     by the name of the part, or "" for the file itself
   */
  public List<Result> runParts(Path weaveFile, Function<String, Function<String, Registry>> registries, Way way)
      throws IOException {
    Map<String, List<Step>> scenarios;
    try (Weaver.Application application = application(weaveFile, registries, way)) {
      scenarios = checked(application);
    }
    List<Result> results = new ArrayList<>();
    for (var scenario : scenarios.entrySet()) {
      try (Weaver.Application application = application(weaveFile, registries, way)) {
        results.add(new Result(scenario.getKey(), way.run(application, scenario.getValue())));
      }
    }
    return results;
  }

  private Weaver.Application application(Path weaveFile, Function<String, Function<String, Registry>> registries, Way way)
      throws IOException {
    Function<String, Registry> parts = registries.apply("scenario-" + UUID.randomUUID());
    return Weaver.application(weaveFile, Start.offers(), part -> {
      Registry registry = parts.apply(part);
      return part.isEmpty() && persons != null ? registry.signIn(way.signIn(persons)) : registry;
    });
  }

  private static void throwProblems(Path file, List<String> problems) {
    if (!problems.isEmpty()) throw new IllegalArgumentException(file + ":\n- " + String.join("\n- ", problems));
  }

  /** A scenario with a wrong name would pass or fail for the wrong reason, so none of them runs. */
  private Map<String, List<Step>> checked(Weaver.Application application) {
    List<String> problems = new ArrayList<>();
    Map<String, List<Step>> scenarios = new LinkedHashMap<>();
    tree.get("scenarios").properties().forEach(scenario -> {
      Map<String, String> items = new HashMap<>();
      List<Step> steps = new ArrayList<>();
      for (JsonNode says : scenario.getValue()) {
        List<String> found = new ArrayList<>();
        Step step = step(steps.size() + 1, says, application, items, found);
        for (String problem : found) problems.add(scenario.getKey() + ": step " + (steps.size() + 1) + ": " + problem);
        steps.add(step);
        if (step != null && step.name() != null) items.put(step.name(), step.at());
      }
      scenarios.put(scenario.getKey(), steps);
    });
    if (problems.isEmpty()) offered(scenarios, problems);
    throwProblems(file, problems);
    return scenarios;
  }

  /** When nobody may do it at all, a refusal says nothing about the person. */
  private static void offered(Map<String, List<Step>> scenarios, List<String> problems) {
    Set<String> done = new HashSet<>();
    scenarios.values().forEach(steps -> steps.stream().filter(step -> !isAboutPerson(step))
        .forEach(step -> done.add(step.operation().segment() + " " + step.at())));
    scenarios.forEach((name, steps) -> steps.stream().filter(Scenarios::isAboutPerson)
        .filter(step -> !done.contains(step.operation().segment() + " " + step.at()))
        .forEach(step -> problems.add(name + ": " + step + ": no scenario has a person who may do this")));
  }

  private static boolean isAboutPerson(Step step) {
    return step.refused() == 401 || step.refused() == 403;
  }

  private Step step(int number, JsonNode says, Weaver.Application application, Map<String, String> items, List<String> problems) {
    String as = says.path("as").asText(null);
    if (as != null && (persons == null || persons.person(as) == null)) problems.add("there is no person " + as);
    String verb = says.get("do").asText();
    boolean onAll = verb.equals("create") || verb.equals("list");
    String item = says.path("item").asText(null);
    String at = item == null ? says.path("at").asText(null) : items.get(item);
    if (onAll == (item != null) || at == null && item == null) {
      problems.add(verb + (onAll ? " needs the path of a resource in 'at'" : " needs the name of an item in 'item'"));
      return null;
    }
    if (at == null) {
      problems.add("no step before names an item " + item);
      return null;
    }
    Weaver.Woven woven = application.at(at);
    if (woven == null || !woven.resource().http()) {
      problems.add("the contract has no resource " + at);
      return null;
    }
    Resource resource = woven.resource();
    Operation<?, ?> operation = resource.operations().stream().filter(one -> one.segment().equals(verb)).findFirst().orElse(null);
    if (operation == null) {
      problems.add("the contract offers no " + verb + " at " + at);
      return null;
    }
    ObjectNode with = says.has("with") ? (ObjectNode) says.get("with") : YAML.createObjectNode();
    checkInput(resource, operation, with, items, problems);
    String name = says.path("name").asText(null);
    if (name != null && operation != Operation.CREATE) problems.add("only a new item gets a name");
    if (items.containsKey(name)) problems.add("there is an item " + name + " already");
    JsonNode then = says.get("then");
    if (then != null) checkAnswer(resource, operation, then, items, problems);
    JsonNode refused = says.path("refused");
    return new Step(number, as, operation, at, item, with, name, then,
        refused.isObject() ? refused.get("status").asInt() : refused.asInt(0), refused.path("property").asText(null), refused.path("at").asText(null));
  }

  private static void checkInput(Resource resource, Operation<?, ?> operation, ObjectNode with, Map<String, String> items,
      List<String> problems) {
    Set<String> known = operation == Operation.LIST ? resource.parameters().keySet()
        : operation == Operation.CREATE || operation == Operation.UPDATE ? resource.properties().keySet()
        : operation.action && resource.actions().get(operation.segment()).input() != null
            ? resource.actions().get(operation.segment()).input().properties().keySet() : Set.of();
    with.properties().forEach(input -> {
      if (!known.contains(input.getKey())) problems.add(operation.segment() + " takes no " + input.getKey());
      checkItems(input.getValue(), items, problems);
    });
  }

  private static void checkAnswer(Resource resource, Operation<?, ?> operation, JsonNode then, Map<String, String> items,
      List<String> problems) {
    if (operation == Operation.DELETE) {
      problems.add("a deletion answers nothing");
    } else if (then.isArray() != (operation == Operation.LIST)) {
      problems.add(operation == Operation.LIST ? "'then' of a list holds the names of items" : "'then' holds properties of the item");
    } else if (then.isArray()) {
      then.forEach(name -> checkItem(name, items, problems));
    } else {
      then.properties().forEach(expected -> {
        if (!resource.properties().containsKey(expected.getKey())) problems.add("an item has no " + expected.getKey());
        checkItems(expected.getValue(), items, problems);
      });
    }
  }

  /** The names in a value, which may also stand inside the entries of a list. */
  private static void checkItems(JsonNode value, Map<String, String> items, List<String> problems) {
    if (value.isObject()) checkItem(value.path("item"), items, problems);
    for (JsonNode entry : entries(value)) entry.forEach(inside -> {
      if (isName(inside)) checkItem(inside.get("item"), items, problems);
    });
  }

  private static Iterable<JsonNode> entries(JsonNode value) {
    return value.isArray() ? value : List.of();
  }

  private static boolean isName(JsonNode value) {
    return value.isObject() && value.size() == 1 && value.path("item").isTextual();
  }

  /** What a step says, with the id for each name of an item. An entry of a list is never a name, but may hold some. */
  public static JsonNode value(JsonNode said, Function<String, String> ids) {
    if (said.isObject()) return TextNode.valueOf(ids.apply(said.path("item").asText()));
    if (!said.isArray()) return said;
    ArrayNode list = said.deepCopy();
    for (JsonNode entry : list) {
      if (entry instanceof ObjectNode object) {
        object.properties().forEach(inside -> {
          if (isName(inside.getValue())) inside.setValue(TextNode.valueOf(ids.apply(inside.getValue().get("item").asText())));
        });
      }
    }
    return list;
  }

  /** Whether an answer holds what is expected. Numbers count by their value, and nothing is the same as null. */
  public static boolean same(JsonNode expected, JsonNode found) {
    boolean isNothing = found == null || found.isNull() || found.isMissingNode();
    if (expected.isNull() || isNothing) return expected.isNull() && isNothing;
    if (expected.isNumber() && found.isNumber()) return expected.decimalValue().compareTo(found.decimalValue()) == 0;
    if (!expected.isContainerNode()) return expected.equals(found);
    if (expected.getNodeType() != found.getNodeType() || expected.size() != found.size()) return false;
    if (expected.isArray()) {
      for (int i = 0; i < expected.size(); i++) if (!same(expected.get(i), found.get(i))) return false;
      return true;
    }
    return expected.properties().stream().allMatch(one -> found.has(one.getKey()) && same(one.getValue(), found.get(one.getKey())));
  }

  private static void checkItem(JsonNode name, Map<String, String> items, List<String> problems) {
    if (!items.containsKey(name.asText())) problems.add("no step before names an item " + name.asText());
  }
}
