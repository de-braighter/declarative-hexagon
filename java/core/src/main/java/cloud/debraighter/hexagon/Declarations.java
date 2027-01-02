package cloud.debraighter.hexagon;

import cloud.debraighter.hexagon.rules.Kernel.Kind;
import com.fasterxml.jackson.core.StreamReadFeature;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import com.fasterxml.jackson.dataformat.yaml.YAMLMapper;
import com.networknt.schema.JsonSchema;
import com.networknt.schema.JsonSchemaFactory;
import com.networknt.schema.SpecVersion.VersionFlag;
import com.networknt.schema.ValidationMessage;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Reads the weave file and the contracts it names, and checks that they fit together. It needs no
 * code of the application, so a generator can work from it as well as the {@link Weaver}.
 *
 * @param resources the resources by path, as far as they could be read. Use them only if there are no problems
 * @param channels the channels of the AsyncAPI contract by address
 * @param title the title of the OpenAPI contract, or null
 * @param ui the file that says how the pages differ from the contract, or null
 * @param migrations the file that says what has happened to the data, or null
 * @param documents the file that declares the documents of the resources, or null
 * @param parts the weave files this one is made of, by the name it gives them
 * @param hide what the application does not offer to the outside: a path, a call or the address of a message
 * @param contract whether the file is a contract only: it says what holds and has no inside, so nobody can run it
 * @param keeps the weave files of the contracts this application says it implements
 * @param set what fills an open place, by the place: the name of an offer in the catalogue
 * @param required by path and address, whether somebody outside must send a received message
 * @param problems everything that does not fit together
 */
public record Declarations(Map<String, Resource> resources, Map<String, Channels.Channel> channels,
    String title, Path ui, Path migrations, Path documents, Map<String, Mount> parts, List<String> hide,
    Map<String, String> set, boolean contract, List<Path> keeps, Map<String, Map<String, Boolean>> required, List<String> problems) {
  /**
   * Another weave file as a part of this one.
   *
   * @param weaveFile the weave file of the part, or of the contract an open part asks for
   * @param at the path under which its resources are reached, or null if they keep their paths
   * @param open whether the part is only asked for: the file is a contract, and set chooses who keeps it
   */
  public record Mount(Path weaveFile, String at, boolean open) {}

  /** The weave file. */
  record WeaveFile(String openapi, String asyncapi, String rules, String compositions, String pins, String archive, String ui, String migrations,
      String documents, Map<String, JsonNode> context, Resource.Delegates delegates, Map<String, Special> resources, Map<String, Use> parts,
      List<String> hide, Map<String, String> set, Boolean contract,
      @com.fasterxml.jackson.annotation.JsonProperty("implements") List<String> keeps) {
    WeaveFile {
      resources = resources == null ? Map.of() : resources;
      parts = parts == null ? Map.of() : parts;
      hide = hide == null ? List.of() : hide;
      set = set == null ? Map.of() : set;
      contract = contract != null && contract;
      keeps = keeps == null ? List.of() : keeps;
    }
  }

  /** A part as the weave file names it. */
  record Use(String use, String at, String contract) {}

  /** What is different about one resource. Everything is optional. */
  record Special(
      String driving,
      String usecase,
      String driven,
      String table,
      Map<String, String> columns,
      Map<String, String> references,
      Map<String, JsonNode> totals,
      Map<String, ConsecutiveNumber> numbers,
      Groups.Specification groups,
      History.Specification history,
      ItemFiles.Specification files,
      Own own,
      Map<String, Admitted> seen,
      String state,
      Map<String, Resource.Transition> actions,
      Map<String, String> receive,
      Map<String, String> send,
      Map<String, Boolean> required,
      Map<String, String> hooks,
      Map<String, Rules.Binding> ruleBindings) {

    Special {
      columns = columns == null ? Map.of() : columns;
      references = references == null ? Map.of() : references;
      totals = totals == null ? Map.of() : totals;
      numbers = numbers == null ? Map.of() : numbers;
      seen = seen == null ? Map.of() : seen;
      actions = actions == null ? Map.of() : actions;
      receive = receive == null ? Map.of() : receive;
      send = send == null ? Map.of() : send;
      required = required == null ? Map.of() : required;
      hooks = hooks == null ? Map.of() : hooks;
      ruleBindings = ruleBindings == null ? Map.of() : ruleBindings;
    }

    /** The properties that no column holds. */
    Set<String> unstored() {
      return Resource.unstored(totals.keySet(), files == null ? null : files.files());
    }

    /** What it says by the words that only make sense for items that somebody writes. */
    Map<String, Map<String, ?>> rowWords() {
      Map<String, Map<String, ?>> words = new LinkedHashMap<>();
      words.put("references", references);
      words.put("totals", totals);
      words.put("numbers", numbers);
      words.put("actions", actions);
      words.put("receive", receive);
      words.put("send", send);
      words.put("ruleBindings", ruleBindings);
      return words;
    }
  }

  private static final Special NOTHING = new Special(null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null);
  private static final List<String> CHANGES = List.of("create", "update", "delete");
  private static final ObjectMapper YAML =
      YAMLMapper.builder().enable(DeserializationFeature.ACCEPT_SINGLE_VALUE_AS_ARRAY)
          .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS).build();
  private static final ObjectMapper STRICT_YAML =
      YAMLMapper.builder().enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
          .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS).build();

  /**
   * The OpenAPI contract as the skeleton reads it: what it borrows from another file is in its place.
   * A test that derives its cases from the contract reads it the same way.
   */
  public static JsonNode contract(Path file) throws IOException {
    List<String> problems = new ArrayList<>();
    JsonNode document = OpenApi.read(file, STRICT_YAML, problems);
    if (!problems.isEmpty()) throw new IllegalArgumentException(file + ":\n- " + String.join("\n- ", problems));
    return document;
  }

  /** The channels of the AsyncAPI contract; a contract that cannot be read refuses the weave file, as a weave file would. */
  private static Map<String, Channels.Channel> channelsOf(Path file, List<String> problems) throws IOException {
    try {
      return Channels.read(file, problems);
    } catch (UncheckedIOException unreadable) {
      throw unreadable.getCause();
    }
  }

  /** Mistakes in how the files fit together are collected as problems. A malformed weave file is thrown at once. */
  public static Declarations read(Path weaveFile) throws IOException {
    YamlVersions.check(weaveFile);
    JsonNode tree = YamlFiles.tree(STRICT_YAML, weaveFile);
    List<String> mistakes = schema().validate(tree).stream().map(ValidationMessage::getMessage).sorted().toList();
    if (!mistakes.isEmpty()) {
      throw new IllegalArgumentException(weaveFile + ":\n- " + String.join("\n- ", mistakes));
    }
    WeaveFile file = YAML.treeToValue(tree, WeaveFile.class);
    List<String> problems = new ArrayList<>();
    Path contractFile = file.openapi() == null ? null : weaveFile.resolveSibling(file.openapi());
    JsonNode openapi = contractFile == null ? null : OpenApi.read(contractFile, STRICT_YAML, problems);
    if (openapi != null) problems.addAll(OpenApi.mistakes(openapi));
    Map<String, Contract.Entry> contract = openapi == null ? Map.of() : Contract.read(openapi, problems);
    Map<String, Channels.Channel> channels = file.asyncapi() == null ? Map.of()
        : channelsOf(weaveFile.resolveSibling(file.asyncapi()), problems);
    Map<String, Path> ruleSchemas = file.openapi() == null ? Map.of()
        : Map.of("openapi", weaveFile.resolveSibling(file.openapi()));
    Rules rules = Rules.compile(
        file.rules() == null ? null : weaveFile.resolveSibling(file.rules()),
        file.compositions() == null ? null : weaveFile.resolveSibling(file.compositions()),
        file.pins() == null ? null : weaveFile.resolveSibling(file.pins()),
        ruleSchemas, file.context(), weaveFile,
        file.archive() == null ? null : weaveFile.resolveSibling(file.archive()).toAbsolutePath().normalize());
    Declarations declarations = new Declarations(new TreeMap<>(), channels,
        openapi == null ? null : openapi.path("info").path("title").asText(null),
        file.ui() == null ? null : weaveFile.resolveSibling(file.ui()),
        file.migrations() == null ? null : weaveFile.resolveSibling(file.migrations()),
        file.documents() == null ? null : weaveFile.resolveSibling(file.documents()), new LinkedHashMap<>(), file.hide(), new TreeMap<>(file.set()), file.contract(),
        file.keeps().stream().map(weaveFile::resolveSibling).toList(), new TreeMap<>(), problems);
    file.parts().forEach((name, part) ->
        declarations.parts().put(name, new Mount(weaveFile.resolveSibling(part.use() == null ? part.contract() : part.use()), part.at(), part.use() == null)));

    Set<String> paths = new TreeSet<>(contract.keySet());
    paths.addAll(file.resources().keySet());
    Map<String, Contract.Entry> kept = new TreeMap<>(contract);
    kept.keySet().removeIf(path -> !declarations.isKept(file, path));
    kept.replaceAll((path, entry) -> file.resources().get(path) == null ? entry : entry.without(file.resources().get(path).unstored()));
    for (String path : paths) {
      Special special = file.resources().get(path) == null ? NOTHING : file.resources().get(path);
      Contract.Entry entry = file.openapi() == null ? declarations.fromMessages(path, special) : contract.get(path);
      if (entry == null) {
        if (file.openapi() != null) problems.add(path + ": woven, but there is no usable resource in the contract");
      } else if (!file.resources().containsKey(path)) {
        problems.add(path + ": in the contract, but not woven");
      } else {
        declarations.resources().put(path, declarations.resource(path, file.openapi() != null, entry, file.delegates(), special, rules, kept));
      }
    }
    declarations.checkStoredRuleTables();
    declarations.relate();
    declarations.checkHistories();
    declarations.checkFiles();
    return declarations;
  }

  /** Whether the items of a path lie in tables. Groups do not. */
  private boolean isKept(WeaveFile file, String path) {
    if (!file.resources().containsKey(path)) return false;
    Special special = file.resources().get(path) == null ? NOTHING : file.resources().get(path);
    return special.groups() == null && delegates(file.delegates(), special).driven().equals(Registry.SQL);
  }

  /** Checks the references once all resources are read, and tells each resource of those that concern it. */
  private void relate() {
    List<ItemReference> references = new ArrayList<>();
    resources.values().forEach(resource -> resource.references().forEach((property, to) -> {
      String problem = referenceProblem(resource, property, to);
      if (problem != null) {
        problems.add(resource.path() + ": references: " + problem);
        return;
      }
      Resource named = resources.get(to);
      references.add(new ItemReference(resource.path(), property, to, held(resource, property), held(named, "id")));
    }));
    Set<String> asked = resources.values().stream().flatMap(resource -> asks(resource).stream()).collect(Collectors.toSet());
    Set<String> totalled = resources.values().stream().flatMap(resource -> totals(resource).stream()).collect(Collectors.toSet());
    Map<String, List<Resource>> histories = resources.values().stream().filter(resource -> resource.history() != null)
        .collect(Collectors.groupingBy(resource -> resource.history().of()));
    Map<String, ItemReference> links = fileLinks();
    if (references.isEmpty() && asked.isEmpty() && totalled.isEmpty() && histories.isEmpty() && links.isEmpty()) return;
    Map<String, ItemTable> tables = new TreeMap<>();
    Stream.concat(asked.stream(), totalled.stream()).forEach(path -> tables.put(path, table(resources.get(path).stored())));
    resources.replaceAll((path, resource) -> {
      Map<String, ItemTable> askable = new TreeMap<>(tables);
      askable.keySet().removeIf(one -> !asks(resource).contains(one) && !(one.equals(path) && asked.contains(one)));
      Map<String, ItemTable> asksForTotals = new TreeMap<>(tables);
      asksForTotals.keySet().retainAll(totals(resource));
      return resource.relatedBy(related(path, references, links), askable, asksForTotals, histories.getOrDefault(path, List.of()), List.of());
    });
    // The files of an item go with it as their own store removes them, so that store has to know what concerns them.
    resources.replaceAll((path, resource) -> resource.relatedBy(resource.related(), resource.askable(), resource.totalled(), resource.histories(),
        links.values().stream().filter(link -> link.to().equals(path)).map(link -> resources.get(link.from())).toList()));
  }

  /** The references of a resource and those to it. A link of a file concerns the file alone, since it lets the item go. */
  private static List<ItemReference> related(String path, List<ItemReference> references, Map<String, ItemReference> links) {
    return Stream.concat(references.stream().filter(one -> one.from().equals(path) || one.to().equals(path)), Stream.ofNullable(links.get(path))).toList();
  }

  /** The link of each file to its item, by the path of the files. */
  private Map<String, ItemReference> fileLinks() {
    Map<String, ItemReference> links = new TreeMap<>();
    resources.values().stream().filter(resource -> resource.files() != null && resources.containsKey(resource.files().of())).forEach(resource -> {
      String property = resource.files().property(ItemFiles.Word.ITEM);
      String to = resource.files().of();
      links.put(resource.path(), new ItemReference(resource.path(), property, to, held(resource, property), held(resources.get(to), "id")));
    });
    return links;
  }

  /** Files lie at items that somebody writes, and must not show people what the items themselves keep from them. */
  private void checkFiles() {
    resources.values().stream().filter(resource -> resource.files() != null && resources.containsKey(resource.files().of()))
        .forEach(resource -> resource.files().sourceProblems(resource, resources.get(resource.files().of()))
            .forEach(problem -> problems.add(resource.path() + ": files: " + problem)));
  }

  /** A history must not tell people what the items themselves keep from them. */
  private void checkHistories() {
    resources.values().stream().filter(resource -> resource.history() != null && resources.containsKey(resource.history().of()))
        .forEach(resource -> resource.history().openProblems(resource, resources.get(resource.history().of()))
            .forEach(problem -> problems.add(resource.path() + ": history: " + problem)));
  }

  private static Set<String> asks(Resource resource) {
    return resource.ruleBindings().values().stream().flatMap(binding -> binding.asks().stream()).collect(Collectors.toSet());
  }

  private static Set<String> totals(Resource resource) {
    return Stream.concat(resource.totals().values().stream().map(RuleQuestion::of), Stream.ofNullable(resource.groups()).map(Groups::of))
        .collect(Collectors.toSet());
  }

  private static ItemTable table(Resource resource) {
    Map<String, String> types = new LinkedHashMap<>();
    resource.properties().forEach((property, schema) -> types.put(property, Resource.type(schema)));
    return new ItemTable(resource.table(), resource.columns(), types);
  }

  private static ItemReference.Held held(Resource resource, String property) {
    return new ItemReference.Held(resource.table(), resource.columns().get("id"), resource.columns().get(property));
  }

  private String referenceProblem(Resource resource, String property, String to) {
    ObjectNode schema = resource.properties().get(property);
    if (schema == null) return "the contract has no property '" + property + "'";
    if (property.equals("id")) return "'id' names the item itself";
    if (!Resource.type(schema).equals("string")) return "'" + property + "' is no text, so it cannot hold an id";
    Resource named = resources.get(to);
    if (named == null) return "'" + property + "' names " + to + ", which is no resource of this file";
    if (named.groups() != null) return "'" + property + "' names " + to + ", whose items are groups";
    return Stream.of(resource, named).filter(one -> !one.delegates().driven().equals(Registry.SQL)).findFirst()
        .map(one -> "'" + property + "' needs the driven adapter '" + Registry.SQL + "' at " + one.path()).orElse(null);
  }

  /** Every writer sharing a revision-protected table needs the same storage protocol. */
  private void checkStoredRuleTables() {
    resources.values().stream().filter(Resource::tracksRevision).map(Resource::table).distinct().forEach(table -> {
      List<String> paths = resources.values().stream()
          .filter(resource -> resource.groups() == null && resource.delegates().driven().equals(Registry.SQL) && resource.table().equals(table))
          .map(Resource::path).toList();
      if (paths.size() > 1) problems.add("Revision-protected table '" + table + "' is woven by " + paths);
    });
  }

  /**
   * Without an OpenAPI contract, a resource is what its messages say: an item has the form of the
   * message that brings it, and the operations are the ones that messages call.
   */
  private Contract.Entry fromMessages(String path, Special special) {
    Channels.Channel source = special.receive().entrySet().stream()
        .sorted(Comparator.comparingInt(on -> CHANGES.contains(on.getValue()) ? CHANGES.indexOf(on.getValue()) : CHANGES.size()))
        .map(on -> Optional.ofNullable(channels.get(on.getKey()))).findFirst().flatMap(found -> found).orElse(null);
    if (source == null || !(source.payload() instanceof ObjectNode schema)) {
      problems.add(path + ": without an OpenAPI contract it has to receive a message of the AsyncAPI contract");
      return null;
    }
    Set<Operation<?, ?>> operations = Contract.operations();
    Stream.concat(special.receive().values().stream(), special.actions().keySet().stream())
        .forEach(name -> operations.add(operation(name)));
    Map<String, ObjectNode> properties = new LinkedHashMap<>();
    schema.path("properties").properties().forEach(property -> {
      if (property.getValue() instanceof ObjectNode known) properties.put(property.getKey(), known);
    });
    String name = path.substring(path.lastIndexOf('/') + 1);
    return new Contract.Entry(Operation.capitalized(name), operations, schema, properties, Map.of(), false, Resource.Versioning.NONE, Map.of(), Map.of(), List.of(), Map.of(), Map.of());
  }

  private static Resource.Delegates delegates(Resource.Delegates defaults, Special special) {
    return defaults == null
        ? new Resource.Delegates(
            first(special.driving(), Registry.REST), first(special.usecase(), Registry.CRUD), first(special.driven(), Registry.SQL))
        : new Resource.Delegates(
            first(special.driving(), defaults.driving(), Registry.REST),
            first(special.usecase(), defaults.usecase(), Registry.CRUD),
            first(special.driven(), defaults.driven(), Registry.SQL));
  }

  private Resource resource(
      String path, boolean http, Contract.Entry entry, Resource.Delegates defaults, Special special, Rules rules,
      Map<String, Contract.Entry> entries) {
    Resource.Delegates delegates = delegates(defaults, special);
    boolean sql = delegates.driven().equals(Registry.SQL);

    Contract.Entry kept = entry.without(special.unstored());
    for (String property : special.columns().keySet()) {
      if (!entry.properties().containsKey(property)) {
        problems.add(path + ": columns: the contract has no property '" + property + "'");
      }
    }
    if (!sql && (special.table() != null || !special.columns().isEmpty())) {
      problems.add(path + ": table and columns have no effect with driven adapter '" + delegates.driven() + "'");
    }
    Contract.Entry reached = entry.reachedBy(
        special.receive().values().stream().filter(CHANGES::contains).map(Declarations::operation));
    checkHooks(path, reached, special, delegates);
    // Without handwritten code in between, the default has to understand every parameter. It finds and sorts by what is stored.
    boolean allDefault = sql && delegates.driving().equals(Registry.REST) && delegates.usecase().equals(Registry.CRUD);
    if (allDefault && special.hooks().keySet().stream().noneMatch(
        key -> key.equals(Hook.Point.QUERY) || key.endsWith("beforeList"))) {
      entry.parameters().forEach((name, parameter) -> {
        String problem = SearchParameters.problem(name, (ObjectNode) parameter.path("schema"), kept.properties());
        if (problem != null) problems.add(path + ": parameter '" + name + "' " + problem);
      });
    }
    checkActions(path, http, entry, special);
    checkReceive(path, entry, special);
    // Parts of the application's own might drop the condition without a word.
    if (entry.versioning().expected() && !(delegates.driving().equals(Registry.REST) && delegates.usecase().equals(Registry.CRUD))) {
      problems.add(path + ": If-Match needs the driving adapter '" + Registry.REST + "' and the use case '" + Registry.CRUD + "'");
    }
    if (!(delegates.driving().equals(Registry.REST) && delegates.usecase().equals(Registry.CRUD) && sql)) {
      entry.togethers().keySet().forEach(action -> problems.add(path + ": '" + action + "' with several items needs the driving adapter '"
          + Registry.REST + "', the use case '" + Registry.CRUD + "' and the driven adapter '" + Registry.SQL + "'"));
    }
    Map<String, Resource.Transition> actions = new LinkedHashMap<>();
    special.actions().forEach((action, transition) -> {
      Resource.Input input = entry.inputs().get(action);
      actions.put(action, transition.with(input, entry.togethers().get(action)));
      checkInput(path + ": action '" + action + "'", entry, special, delegates, transition,
          input == null ? Map.of() : input.properties(), key -> Hook.Point.parse(key).filter(point -> point.operation() == operation(action)).isPresent());
      if (transition.due() == null) return;
      try {
        Due.check(transition, kept, delegates.driven(), input, special.actions().values());
      } catch (IllegalArgumentException error) {
        problems.add(path + ": action '" + action + "': due: " + error.getMessage());
      }
    });

    RuleQuestion.Others others = new RuleQuestion.Others(path, special.references(), entries);
    Map<String, RuleBinding> ruleBindings = Map.of();
    try {
      ruleBindings = rules.bind(reached.without(special.unstored()), delegates, special.hooks(), special.ruleBindings(), special.state(), actions,
          others);
    } catch (IllegalArgumentException error) {
      problems.add(path + ": " + error.getMessage());
    }
    for (RuleBinding binding : ruleBindings.values()) {
      actions.forEach((action, transition) -> transition.set().keySet().stream().filter(binding.outputs()::containsKey)
          .forEach(property -> problems.add(path + ": action '" + action + "': set: '" + property
              + "' already gets its value from the rule '" + binding.name() + "'")));
    }

    Map<String, RuleQuestion> totals = new LinkedHashMap<>();
    special.totals().forEach((property, specification) -> {
      try {
        Kind kind = totalKind(entry, delegates, special, property);
        totals.put(property, rules.total(kept, specification, kind, actions, others));
      } catch (IllegalArgumentException error) {
        problems.add(path + ": total '" + property + "': " + error.getMessage());
      }
    });

    Map<String, ConsecutiveNumber> numbers = new LinkedHashMap<>();
    for (var number : special.numbers().entrySet()) {
      try {
        number.getValue().check(number.getKey(), entry, kept, delegates.driven(), special, ruleBindings);
        numbers.put(number.getKey(), number.getValue());
      } catch (IllegalArgumentException error) {
        problems.add(path + ": number '" + number.getKey() + "': " + error.getMessage());
      }
    }

    Own own = special.own();
    if (own != null) {
      try {
        own.check(http, entry, kept, delegates, special, ruleBindings);
      } catch (IllegalArgumentException error) {
        problems.add(path + ": own: " + error.getMessage());
        own = null;
      }
    }
    List<String> unfit = Seen.problems(special.seen(), http, entry, delegates, special.state());
    unfit.forEach(problem -> problems.add(path + ": seen: " + problem));

    Map<String, String> columns = new LinkedHashMap<>();
    kept.properties().keySet().forEach(property ->
        columns.put(property, special.columns().getOrDefault(property, snakeCase(property))));
    String table = first(special.table(), snakeCase(path.substring(path.lastIndexOf('/') + 1)));
    if (sql) checkNames(path, table, columns);
    if ((entry.versioning().answered() || ruleBindings.values().stream().anyMatch(binding -> binding.usesStored() || binding.hasOutputs()))
        && columns.values().stream().anyMatch(Resource.REVISION_COLUMN::equalsIgnoreCase)) {
      problems.add(path + ": column '" + Resource.REVISION_COLUMN + "' is reserved for the revision of an item");
    }
    List<String> ungrouped = new ArrayList<>();
    Groups groups = Groups.read(entry, delegates.driven(), special, entries,
        (specification, kind) -> rules.total(entry, specification, kind, actions, others), ungrouped);
    ungrouped.forEach(problem -> problems.add(path + ": groups: " + problem));
    History history = special.history() == null ? null : special.history().history();
    List<String> untold = history == null ? List.of() : history.problems(path, entry, delegates.driven(), special, entries);
    untold.forEach(problem -> problems.add(path + ": history: " + problem));
    ItemFiles files = special.files() == null ? null : special.files().files();
    List<String> unfiled = files == null ? List.of() : files.problems(path, entry, delegates.driven(), special, entries);
    unfiled.forEach(problem -> problems.add(path + ": files: " + problem));
    return new Resource(
        path, entry.name(), http, entry.operations(), entry.schema(), entry.properties(), entry.parameters(),
        entry.countsTotal(), entry.versioning(), entry.access(), entry.words(), entry.documentTypes(), delegates, table, columns,
        special.references(), List.of(), Map.of(), totals, Map.of(), numbers, groups, untold.isEmpty() ? history : null, List.of(),
        unfiled.isEmpty() ? files : null, List.of(), own, unfit.isEmpty() ? special.seen() : Map.of(), special.state(), actions, special.receive(),
        send(path, entry, special), special.hooks(), ruleBindings, Map.of(), null);
  }

  /** Whether a total is a whole or any number, once it can be one. */
  private static Kind totalKind(Contract.Entry entry, Resource.Delegates delegates, Special special, String property) {
    ObjectNode schema = entry.properties().get(property);
    requireTotal(schema != null, "the contract has no such property");
    requireTotal(schema.path("readOnly").asBoolean(), "the property has to be read-only, since nobody writes a total");
    String type = Resource.type(schema);
    requireTotal(type.equals("integer") || type.equals("number"), "the property is no number");
    requireTotal(delegates.driven().equals(Registry.SQL), "it needs the driven adapter '" + Registry.SQL + "'");
    requireTotal(!special.columns().containsKey(property), "a total is not stored, so it has no column");
    special.actions().forEach((action, transition) ->
        requireTotal(!transition.set().containsKey(property), "the action '" + action + "' sets it, but nobody writes a total"));
    return type.equals("integer") ? Kind.INTEGER : Kind.NUMBER;
  }

  private static void requireTotal(boolean condition, String message) {
    if (!condition) throw new IllegalArgumentException(message);
  }

  /** Names cannot be bound as parameters of a statement, so only plain identifiers are accepted. */
  private void checkNames(String path, String table, Map<String, String> columns) {
    Stream.concat(Stream.of(table), columns.values().stream())
        .filter(name -> !name.matches("[A-Za-z_][A-Za-z0-9_]*"))
        .forEach(name -> problems.add(path + ": '" + name + "' is not a valid table or column name"));
    if (columns.values().stream().distinct().count() < columns.size()) {
      problems.add(path + ": two properties share a column");
    }
  }

  private void checkHooks(String path, Contract.Entry entry, Special special, Resource.Delegates delegates) {
    for (String key : special.hooks().keySet()) {
      Hook.Point point = Hook.Point.parse(key).orElse(null);
      if (key.equals(Hook.Point.QUERY)) {
        if (!delegates.driven().equals(Registry.SQL)) {
          problems.add(path + ": hook " + key + " has no effect with driven adapter '" + delegates.driven() + "'");
        }
      } else if (point == null) {
        problems.add(path + ": there is no hook point '" + key + "'");
      } else if (!entry.operations().contains(point.operation())
          && (point.layer() != Hook.Layer.DRIVEN || point.operation().action)) {
        // The driven adapter is different: it also reads before an update or a delete.
        problems.add(path + ": hook " + key + " has no effect, because the contract has no such operation");
      }
    }
  }

  /** The actions of the contract and of the weave file must be the same, and their states must exist. */
  private void checkActions(String path, boolean http, Contract.Entry entry, Special special) {
    Set<String> offered = new TreeSet<>();
    entry.operations().stream().filter(o -> o.action).forEach(o -> offered.add(o.segment()));
    for (String action : offered) {
      // Without a contract an unknown action can only come from receive, where it is reported.
      if (http && !special.actions().containsKey(action)) {
        problems.add(path + ": action '" + action + "' is in the contract, but has no entry under actions");
      }
    }
    for (String action : special.actions().keySet()) {
      if (!offered.contains(action)) {
        problems.add(path + ": action '" + action + "' is not in the contract, expected POST " + path + "/{id}/" + action);
      }
    }
    if (special.actions().isEmpty()) {
      if (special.state() != null) problems.add(path + ": state has no effect without actions");
      return;
    }
    JsonNode property = special.state() == null ? null : entry.properties().get(special.state());
    if (property == null || property.path("enum").isEmpty()) {
      problems.add(path + ": actions need 'state', the name of a property with an enum");
      return;
    }
    List<String> states = new ArrayList<>();
    property.path("enum").forEach(state -> states.add(state.asText()));
    if (!states.contains(property.path("default").asText())) {
      problems.add(path + ": property '" + special.state() + "' needs a default, the state of a new item");
    }
    special.actions().forEach((action, transition) -> {
      List<String> named = new ArrayList<>(transition.from());
      named.add(transition.to());
      for (String state : named) {
        if (!states.contains(state)) {
          problems.add(path + ": action '" + action + "' names the state '" + state + "', the contract knows " + states);
        }
      }
    });
  }

  /** Every input has to arrive somewhere: in a property that only actions write, or in a hook. */
  private void checkInput(String where, Contract.Entry entry, Special special, Resource.Delegates delegates,
      Resource.Transition transition, Map<String, ObjectNode> inputs, Predicate<String> hookPoint) {
    transition.set().forEach((target, name) -> {
      JsonNode input = inputs.get(name);
      JsonNode property = entry.properties().get(target);
      if (input == null) {
        problems.add(where + ": set: the request body of the contract has no property '" + name + "'");
      } else if (property == null) {
        problems.add(where + ": set: the contract has no property '" + target + "'");
      } else if (target.equals("id") || target.equals(special.state()) || !property.path("readOnly").asBoolean()) {
        problems.add(where + ": set: '" + target + "' must be a read-only property, but neither the id nor the state");
      } else if (!Resource.type(input).equals(Resource.type(property))
          || property.has("enum") && !property.path("enum").equals(input.path("enum"))) {
        problems.add(where + ": set: '" + name + "' has other values than '" + target + "'");
      }
    });
    // A rule says what it reads, handwritten code does not.
    Map<Boolean, List<String>> hooks = special.hooks().entrySet().stream().filter(hook -> hookPoint.test(hook.getKey()))
        .map(Map.Entry::getValue).collect(Collectors.partitioningBy(special.ruleBindings()::containsKey));
    boolean handwritten = !delegates.usecase().equals(Registry.CRUD) || !hooks.get(false).isEmpty();
    Predicate<String> read = name -> hooks.get(true).stream()
        .anyMatch(rule -> special.ruleBindings().get(rule).inputs().values().stream().anyMatch(source -> reads(source, "input." + name)));
    inputs.keySet().stream().filter(name -> !handwritten && !transition.set().containsValue(name) && !read.test(name)).forEach(name ->
        problems.add(where + ": nothing uses the input '" + name + "', neither set nor a hook"));
  }

  /** Whether an input of a rule is this source, takes it as one of several, or asks other items a question that compares with it. */
  private static boolean reads(JsonNode input, String source) {
    return input.isTextual() ? input.asText().equals(source)
        : Stream.of(input.path("first").valueStream(), input.path("where").valueStream(), input.path("where").valueStream().flatMap(JsonNode::valueStream))
            .flatMap(values -> values)
            .anyMatch(value -> value.isTextual() && value.asText().equals(source));
  }

  /** Which operation sends to which channel. */
  private Map<Operation<?, ?>, String> send(String path, Contract.Entry entry, Special special) {
    Map<Operation<?, ?>, String> send = new HashMap<>();
    special.send().forEach((name, channel) -> {
      Operation<?, ?> operation = operation(name);
      if (!entry.operations().contains(operation) || operation == Operation.LIST || operation == Operation.READ) {
        problems.add(path + ": send: '" + name + "' is not a create, update, delete or action of the contract");
      } else if (!channels.containsKey(channel) || !channels.get(channel).send()) {
        problems.add(path + ": send: the AsyncAPI contract does not send on '" + channel + "'");
      } else {
        send.put(operation, channel);
      }
    });
    return send;
  }

  private void checkReceive(String path, Contract.Entry entry, Special special) {
    special.required().keySet().stream().filter(address -> !special.receive().containsKey(address))
        .forEach(address -> problems.add(path + ": required: '" + address + "' is not a message this resource receives"));
    if (!special.required().isEmpty()) required.put(path, special.required());
    special.receive().forEach((channel, action) -> {
      if (!special.actions().containsKey(action) && !CHANGES.contains(action)) {
        problems.add(path + ": receive: '" + action + "' is neither create, update, delete nor an action of this resource");
      }
      if (entry.inputs().containsKey(action) && entry.inputs().get(action).required()) {
        problems.add(path + ": receive: a message cannot give the input that '" + action + "' requires");
      }
      Channels.Channel known = channels.get(channel);
      if (known == null || !known.receive()) {
        problems.add(path + ": receive: the AsyncAPI contract does not receive on '" + channel + "'");
      } else if (!known.payload().path("properties").has("id")) {
        problems.add(path + ": receive: the message on '" + channel + "' needs the property 'id' to name the item");
      }
    });
  }

  private static Operation<?, ?> operation(String name) {
    return Operation.named(Operation.capitalized(name));
  }

  private static String snakeCase(String name) {
    return name.replaceAll("([a-z0-9])([A-Z])", "$1_$2").replace('-', '_').toLowerCase();
  }

  private static String first(String... candidates) {
    for (String candidate : candidates) if (candidate != null) return candidate;
    throw new IllegalStateException();
  }

  /** The form of the weave file is defined once, in a JSON Schema that every language can use. */
  private static JsonSchema schema() throws IOException {
    try (InputStream stream = Declarations.class.getResourceAsStream("/weave.schema.json")) {
      return JsonSchemaFactory.getInstance(VersionFlag.V202012).getSchema(stream);
    }
  }
}
