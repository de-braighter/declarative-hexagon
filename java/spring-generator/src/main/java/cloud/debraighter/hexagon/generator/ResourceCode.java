package cloud.debraighter.hexagon.generator;

import static java.util.stream.Collectors.joining;

import cloud.debraighter.hexagon.Channels;
import cloud.debraighter.hexagon.Hook;
import cloud.debraighter.hexagon.Operation;
import cloud.debraighter.hexagon.Registry;
import cloud.debraighter.hexagon.Resource;
import cloud.debraighter.hexagon.RuleBinding;
import cloud.debraighter.hexagon.SearchParameters;
import com.fasterxml.jackson.databind.JsonNode;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Function;
import javax.lang.model.SourceVersion;

/** Writes the classes of one resource. Only what the declarations use appears in them. */
final class ResourceCode {
  /** What a hook gets and returns, depending on its point. */
  private enum Kind { ITEM, ID, SEARCH, PAGE, QUERY }

  private final Resource resource;
  private final Map<String, Channels.Channel> channels;
  private final boolean http;
  private final List<String> problems;
  private final Path project;

  private final String type;
  private final String item;
  private final Map<String, Field> fields = new LinkedHashMap<>();
  private final Map<String, Field> parameters = new LinkedHashMap<>();
  /** What the contract offers and what messages call. */
  private final Set<Operation<?, ?>> operations = new LinkedHashSet<>();
  private final boolean searches;

  private final Map<String, String> types = new TreeMap<>();
  /** The class that is being written needs these hooks. */
  private final Set<String> needed = new LinkedHashSet<>();
  private final Map<String, Kind> hooks = new TreeMap<>();
  private final Set<String> placed = new TreeSet<>();

  ResourceCode(Resource resource, Map<String, Channels.Channel> channels, boolean http, List<String> problems, Path project) {
    this.resource = resource;
    this.channels = channels;
    this.http = http;
    this.problems = problems;
    this.project = project;
    this.type = Names.type(resource.name(), "Item");
    this.item = Names.variable(resource.name(), "Item");
    if (!Names.valid(type)) problems.add(resource.path() + ": the schema '" + resource.name() + "' has no name in Java");
    checkSchema(resource.path(), resource.schema(), false);
    Set<String> required = new TreeSet<>();
    resource.schema().path("required").forEach(name -> required.add(name.asText()));
    resource.properties().forEach((name, schema) -> fields.put(name, Field.of(
        resource.path(), name, schema, required.contains(name), Names.type(type + Names.type(name), "Value"), problems)));
    resource.parameters().forEach((name, parameter) -> {
      JsonNode schema = parameter.path("schema");
      Field property = fields.get(name);
      boolean enumeration = property != null && property.enumeration();
      if (enumeration && !schema.path("enum").equals(property.schema().path("enum"))) {
        problems.add(resource.path() + ": parameter '" + name + "' must allow the same values as the property");
      }
      parameters.put(name, Field.of(resource.path(), name, schema, parameter.path("required").asBoolean(),
          enumeration ? property.type() : null, problems));
    });
    resource.hookNames().forEach((key, name) -> {
      boolean onAction = Hook.Point.parse(key).filter(point -> point.operation().action).isPresent();
      if (onAction && resource.ruleBindings().containsKey(name)) {
        problems.add(resource.path() + ": the generator has no code for the rule '" + name + "' at " + key);
      }
    });
    operations.addAll(resource.operations());
    resource.receive().values().forEach(name -> operations.add(switch (name) {
      case "create" -> Operation.CREATE;
      case "update" -> Operation.UPDATE;
      case "delete" -> Operation.DELETE;
      default -> Operation.action(name);
    }));
    searches = !parameters.isEmpty() || resource.hookNames().keySet().stream()
        .anyMatch(key -> key.equals(Hook.Point.QUERY) || key.endsWith("beforeList"));
  }

  /** The record of what an action takes besides the id. */
  private String input(String action, Resource.Transition transition) {
    String where = resource.path() + ": action '" + action + "'";
    JsonNode schema = transition.input().schema();
    checkSchema(where, schema, false);
    Set<String> required = new TreeSet<>();
    schema.path("required").forEach(name -> required.add(name.asText()));
    Map<String, Field> input = new LinkedHashMap<>();
    transition.input().properties().forEach((name, property) -> {
      if (!transition.set().containsValue(name)) {
        problems.add(where + ": the generator has no Java for the input '" + name + "', which only a hook uses");
      }
      String enumeration = transition.set().entrySet().stream().filter(set -> set.getValue().equals(name))
          .map(set -> fields.get(set.getKey())).filter(Field::enumeration).map(Field::type).findFirst().orElse(null);
      input.put(name, Field.of(where, name, property, required.contains(name), enumeration, problems));
    });
    return "/** What '" + action + "' takes. */\npublic record " + inputType(action) + "(\n" + input.values().stream()
        .map(field -> "    " + component(field, field.required())).collect(joining(",\n")) + ") {}\n";
  }

  private String inputType(String action) {
    return type + Names.type(action) + "Input";
  }

  /** The variable for the input, which must not be the one for the item. */
  private String input() {
    return item.equals("input") ? "given" : "input";
  }

  private boolean takesInput(Operation<?, ?> action) {
    return resource.actions().get(action.segment()).input() != null;
  }

  /** A rule about the whole item would silently disappear from the code, so it is reported instead. */
  private void checkSchema(String where, JsonNode schema, boolean mayBeOpen) {
    Set<String> known = Set.of("type", "properties", "required", "additionalProperties", "components", "description",
        "title", "example", "examples", "deprecated", "$comment");
    schema.fieldNames().forEachRemaining(keyword -> {
      if (!known.contains(keyword)) problems.add(where + ": the generator has no Java for '" + keyword + "' of the whole schema");
    });
    JsonNode more = schema.path("additionalProperties");
    if (more.isObject() || more.asBoolean() && !mayBeOpen) {
      problems.add(where + ": the generator has no Java for additionalProperties");
    }
    schema.path("required").forEach(name -> {
      if (!schema.path("properties").has(name.asText())) {
        problems.add(where + ": '" + name.asText() + "' is required, but is not a property");
      }
    });
  }

  private void add(String name, String body) {
    String other = types.put(name, body);
    if (other != null && !other.equals(body)) problems.add(resource.path() + ": two classes would have the name " + name);
  }

  /** Returns the bodies of the classes by name. */
  Map<String, String> write() {
    add(type, record());
    fields.values().stream().filter(Field::enumeration).forEach(field -> add(field.type(), enumeration(field)));
    if (searches && has(Operation.LIST)) add(type + "Search", search());
    if (resource.http()) add(type + "Controller", controller());
    resource.actions().forEach((action, transition) -> {
      if (transition.input() != null) add(inputType(action), input(action, transition));
    });
    add(type + "Service", service());
    add(type + "Repository", resource.delegates().driven().equals(Registry.SQL) ? repository() : ownRepository());
    if (!resource.receive().isEmpty()) add(type + "Receiver", receiver());
    if (!resource.send().isEmpty()) add(type + "Sender", sender());
    hooks.forEach((name, kind) -> {
      if (!Names.valid(hookType(name))) problems.add(resource.path() + ": the hook '" + name + "' has no name in Java");
      add(hookType(name), hook(name, kind));
    });
    resource.ruleBindings().forEach((name, binding) -> {
      if (!Names.valid(hookType(name))) problems.add(resource.path() + ": the hook '" + name + "' has no name in Java");
      add(hookType(name), RuleCode.write(hookType(name), type, binding, fields, resource.managedOutputs(), http, project));
    });
    for (String key : resource.hookNames().keySet()) {
      if (!placed.contains(key)) problems.add(resource.path() + ": the readable code has no place for the hook " + key);
    }
    return types;
  }

  List<String> enumParameters() {
    return parameters.values().stream().filter(Field::enumeration).map(Field::type).toList();
  }

  String table() {
    String table = "\"" + resource.table() + "\"";
    return "\ncreate table if not exists " + table + " (\n"
        + fields.values().stream().map(field -> "  " + column(field.name()) + " " + switch (field.type()) {
          case "Long" -> "bigint";
          case "BigDecimal" -> "decfloat";
          case "Boolean" -> "boolean";
          default -> "varchar";
        } + (field.name().equals("id") ? " primary key" : "")).collect(joining(",\n"))
        + "\n);" + (resource.requiresRevision()
        ? "\nalter table " + table + " add column if not exists " + revisionColumn() + " varchar;" : "");
  }

  // The item

  private String record() {
    StringBuilder body = new StringBuilder("public record " + type + "(\n");
    body.append(fields.values().stream()
        // What is read-only is set by the service, so a request does not need it.
        .map(field -> "    " + (resource.managedOutputs().contains(field.name())
            ? "@JsonProperty(access = JsonProperty.Access.READ_ONLY) " : "")
            + component(field, field.required() && !field.readOnly())).collect(joining(",\n")));
    if (resource.actions().values().stream().allMatch(action -> !action.set().isEmpty())) return body + ") {}\n";
    Field state = fields.get(resource.state());
    return body + ") {\n\n  public " + type + " with" + Names.type(state.name()) + "(" + state.type() + " " + state.name() + ") {\n"
        + "    return " + create(type, fields.values(), Field::name) + ";\n  }\n}\n";
  }

  private static String component(Field field, boolean required) {
    return (required ? "@NotNull " : "") + field.rules() + field.type() + " " + field.name();
  }

  private String enumeration(Field field) {
    List<String> constants = new ArrayList<>();
    Set<String> names = new TreeSet<>();
    field.schema().path("enum").forEach(value -> {
      if (value.isNull()) return;
      String constant = Names.constant(value.asText());
      if (!Names.valid(constant)) problems.add(resource.path() + ": '" + value.asText() + "' has no name in Java");
      if (!names.add(constant)) problems.add(resource.path() + ": two values of '" + field.name() + "' would have the name " + constant);
      constants.add("  " + constant + "(" + Names.string(value.asText()) + ")");
    });
    return """
        public enum %1$s {
        %2$s;

          private final String text;

          %1$s(String text) {
            this.text = text;
          }

          /** The value as the contract writes it. */
          @JsonValue
          public String text() {
            return text;
          }

          @JsonCreator
          public static %1$s of(String text) {
            for (%1$s value : values()) {
              if (value.text.equals(text)) return value;
            }
            throw new IllegalArgumentException("Unknown value '" + text + "'");
          }
        }
        """.formatted(field.type(), String.join(",\n", constants));
  }

  private String search() {
    return "/** What the list can be searched for. What is not given is null. */\npublic record " + type + "Search("
        + parameters.values().stream().map(field -> field.type() + " " + field.name()).collect(joining(", ")) + ") {}\n";
  }

  // Driving adapters

  private String controller() {
    needed.clear();
    StringBuilder methods = new StringBuilder();
    if (offers(Operation.LIST)) {
      methods.append("\n  @GetMapping\n  ").append(resource.countsTotal() ? "ResponseEntity<List<" + type + ">>" : "List<" + type + ">")
          .append(" list(").append(parameters.values().stream().map(this::requestParameter).collect(joining(","))).append(") {\n");
      if (searches) methods.append("    ").append(type).append("Search search = ").append(create(type + "Search", parameters.values(), ResourceCode::argument)).append(";\n");
      methods.append(hook("driving", "before", Operation.LIST, "search"))
          .append("    Page<").append(type).append("> page = service.list(").append(searches ? "search" : "").append(");\n")
          .append(hook("driving", "after", Operation.LIST, "page"))
          .append(resource.countsTotal()
              ? "    return ResponseEntity.ok().header(\"X-Total-Count\", String.valueOf(page.total())).body(page.items());\n"
              : "    return page.items();\n")
          .append("  }\n");
    }
    if (offers(Operation.CREATE)) {
      methods.append("\n  @PostMapping\n  @ResponseStatus(HttpStatus.CREATED)\n  ").append(type)
          .append(" create(@Valid @RequestBody ").append(type).append(" ").append(item).append(") {\n")
          .append(called("driving", Operation.CREATE, item, "service.create(UUID.randomUUID().toString(), " + item + ")"))
          .append("  }\n");
    }
    if (offers(Operation.READ)) {
      methods.append("\n  @GetMapping(\"/{id}\")\n  ").append(type).append(" get(@PathVariable(\"id\") String id) {\n")
          .append(called("driving", Operation.READ, "id", "service.get(id)")).append("  }\n");
    }
    if (offers(Operation.UPDATE)) {
      methods.append("\n  @PutMapping(\"/{id}\")\n  ").append(type).append(" update(@PathVariable(\"id\") String id, @Valid @RequestBody ")
          .append(type).append(" ").append(item).append(") {\n")
          .append(called("driving", Operation.UPDATE, item, "service.update(id, " + item + ")")).append("  }\n");
    }
    if (offers(Operation.DELETE)) {
      methods.append("\n  @DeleteMapping(\"/{id}\")\n  @ResponseStatus(HttpStatus.NO_CONTENT)\n  void delete(@PathVariable(\"id\") String id) {\n")
          .append(statement("driving", Operation.DELETE, "id", "service.delete(id)")).append("  }\n");
    }
    for (Operation<?, ?> action : resource.operations()) {
      if (!action.action) continue;
      methods.append("\n  @PostMapping(\"/{id}/").append(action.segment()).append("\")\n  ").append(type).append(" ")
          .append(method(action)).append("(@PathVariable(\"id\") String id").append(!takesInput(action) ? ""
              : ", @Valid @RequestBody" + (resource.actions().get(action.segment()).input().required() ? "" : "(required = false)")
                  + " " + inputType(action.segment()) + " " + input()).append(") {\n")
          .append(called("driving", action, "id", "service." + method(action) + "(id" + (takesInput(action) ? ", " + input() : "") + ")"))
          .append("  }\n");
    }
    return "@RestController\n@RequestMapping(" + Names.string(resource.path()) + ")\n"
        + classWith(type + "Controller", dependencies(type + "Service", "service"), methods);
  }

  private String requestParameter(Field field) {
    JsonNode fallback = field.schema().path("default");
    String options = !fallback.isMissingNode() ? ", defaultValue = " + Names.string(fallback.asText())
        : field.required() ? "" : ", required = false";
    return "\n      @RequestParam(name = " + Names.string(field.name()) + options + ") " + field.rules() + field.type() + " " + argument(field);
  }

  /** The name of a query parameter as a variable. In the contract it may have one that the code needs itself. */
  private static String argument(Field field) {
    return Names.variable(field.name(), "Parameter").equals(field.name()) ? field.name() : field.name() + "Parameter";
  }

  private String receiver() {
    needed.clear();
    StringBuilder subscriptions = new StringBuilder();
    StringBuilder methods = new StringBuilder();
    resource.receive().forEach((channel, name) -> {
      Map<String, Field> message = message(channel);
      String messageType = messageType(channel);
      String method = Names.variable(channel);
      subscriptions.append("    broker.subscribe(").append(Names.string(channel)).append(", ").append(messageType).append(".class, this::").append(method).append(");\n");
      methods.append("\n  void ").append(method).append("(").append(messageType).append(" message) {\n    check(message);\n");
      if (name.equals("create") || name.equals("update")) {
        Operation<?, ?> operation = name.equals("create") ? Operation.CREATE : Operation.UPDATE;
        methods.append("    ").append(type).append(" ").append(item).append(" = ")
            .append(create(type, fields.values(), field -> fromMessage(channel, field, message.get(field.name())))).append(";\n")
            .append(statement("driving", operation, item, "service." + name + "(message.id(), " + item + ")"));
      } else {
        Operation<?, ?> operation = name.equals("delete") ? Operation.DELETE : Operation.action(name);
        String call = "service." + (name.equals("delete") ? "delete" : method(operation));
        boolean before = resource.hookNames().containsKey("driving.before" + operation);
        methods.append(before ? "    String id = message.id();\n" : "")
            .append(statement("driving", operation, "id", call + "(" + (before ? "id" : "message.id()")
                + (operation.action && takesInput(operation) ? ", null" : "") + ")"));
      }
      methods.append("  }\n");
    });
    methods.append("""

          private void check(Object message) {
            Set<ConstraintViolation<Object>> violations = validator.validate(message);
            if (!violations.isEmpty()) throw new ConstraintViolationException(violations);
          }
        """);
    Map<String, String> dependencies = dependencies(type + "Service", "service");
    dependencies.put("validator", "Validator");
    return "/** Turns messages into calls of the service. */\n@Component\n"
        + classWith(type + "Receiver", dependencies, "MessageBroker broker, ", subscriptions, methods);
  }

  private String fromMessage(String channel, Field field, Field sent) {
    if (sent == null || field.readOnly()) return "null";
    String value = "message." + sent.name() + "()";
    if (!field.enumeration()) {
      if (!field.type().equals(sent.type())) problems.add(resource.path() + ": '" + sent.name() + "' has another type in the message on '" + channel + "'");
      return value;
    }
    return sent.required() ? field.type() + ".of(" + value + ")" : value + " == null ? null : " + field.type() + ".of(" + value + ")";
  }

  // The use cases

  private String service() {
    needed.clear();
    StringBuilder methods = new StringBuilder();
    if (has(Operation.LIST)) {
      methods.append("\n  public Page<").append(type).append("> list(").append(searches ? type + "Search search" : "").append(") {\n")
          .append(hook("usecase", "before", Operation.LIST, "search"))
          .append(returned("Page<" + type + ">", "page", "repository.findAll(" + (searches ? "search" : "") + ")", hook("usecase", "after", Operation.LIST, "page")))
          .append("  }\n");
    }
    if (has(Operation.READ)) {
      methods.append("\n  public ").append(type).append(" get(String id) {\n")
          .append(called("usecase", Operation.READ, "id", "found(id, repository.find(id))")).append("  }\n");
    }
    if (has(Operation.CREATE)) {
      methods.append("\n  public ").append(type).append(" create(String id, ").append(type).append(" ").append(item).append(") {\n    ")
          .append(item).append(" = ").append(create(type, fields.values(), field ->
              field.name().equals("id") ? "id" : field.name().equals(resource.state()) ? initialState(field)
                  : field.readOnly() ? "null" : item + "." + field.name() + "()"))
          .append(";\n").append(hook("usecase", "before", Operation.CREATE, item));
      if (managesOutputs() && handwrittenBefore(Operation.CREATE)) {
        methods.append(restoreManaged("id", null));
      }
      methods.append(changed(Operation.CREATE, "repository.insert(" + item + ")")).append("  }\n");
    }
    if (has(Operation.UPDATE)) {
      methods.append("\n  public ").append(type).append(" update(String id, ").append(type).append(" ").append(item).append(") {\n");
      if (resource.requiresRevision()) {
        methods.append("    var snapshot = repository.snapshot(id);\n")
            .append("    ").append(type).append(" existing = snapshot.item();\n");
      } else if (readsBeforeUpdate()) {
        methods.append("    ").append(type).append(" existing = found(id, repository.find(id));\n");
      }
      methods.append("    ").append(item).append(" = ").append(create(type, fields.values(), field ->
              field.name().equals("id") ? "id" : (field.readOnly() ? "existing" : item) + "." + field.name() + "()"))
          .append(";\n").append(hook("usecase", "before", Operation.UPDATE, item));
      if (managesOutputs() && handwrittenBefore(Operation.UPDATE)) {
        methods.append(restoreManaged("id", "existing"));
      }
      String write = resource.requiresRevision()
          ? "repository.update(" + item + ", snapshot" + (managesOutputs() ? ", " + approvalReference(Operation.UPDATE) : "") + ")"
          : "found(id, repository.update(" + item + "))";
      methods.append(changed(Operation.UPDATE, write)).append("  }\n");
    }
    if (has(Operation.DELETE)) {
      methods.append("\n  public ").append(type).append(" delete(String id) {\n")
          .append(hook("usecase", "before", Operation.DELETE, "id"))
          .append("    ").append(type).append(" ").append(item).append(" = found(id, repository.find(id));\n")
          .append("    repository.delete(id);\n").append(after(Operation.DELETE)).append("    return ").append(item).append(";\n  }\n");
    }
    for (Operation<?, ?> action : operations) {
      if (action.action) methods.append(action(action));
    }
    if (methods.indexOf("found(") >= 0) {
      methods.append("\n  private static ").append(type).append(" found(String id, Optional<").append(type).append("> ").append(item).append(") {\n    return ")
          .append(item).append(".orElseThrow(() -> ")
          .append(http ? "new ResponseStatusException(HttpStatus.NOT_FOUND, " : "new NoSuchElementException(")
          .append("\"No item with id \" + id));\n  }\n");
    }
    Map<String, String> dependencies = dependencies(type + "Repository", "repository");
    if (!resource.send().isEmpty()) dependencies.put("sender", type + "Sender");
    return "@Service\npublic " + classWith(type + "Service", dependencies, methods);
  }

  private String action(Operation<?, ?> action) {
    Resource.Transition transition = resource.actions().get(action.segment());
    Field state = fields.get(resource.state());
    String current = item + "." + state.name() + "()";
    String allowed = transition.from().stream()
        .map(from -> current + " != " + state.type() + "." + Names.constant(from)).collect(joining(" && "));
    String changed = transition.set().isEmpty()
        ? item + ".with" + Names.type(state.name()) + "(" + state.type() + "." + Names.constant(transition.to()) + ")"
        : create(type, fields.values(), field -> {
          String input = transition.set().get(field.name());
          if (field.name().equals(state.name())) return state.type() + "." + Names.constant(transition.to());
          if (input == null) return item + "." + field.name() + "()";
          return (transition.input().required() ? "" : input() + " == null ? null : ") + input() + "." + input + "()";
        });
    // The revision of a managed item covers its state, so one condition is enough.
    String write = managesOutputs()
        ? "repository.update(" + changed + ", snapshot, " + type + "Repository::ensureManaged)"
        : "repository.update(" + changed + ", " + current + ")";
    String load = managesOutputs()
        ? "    var snapshot = repository.snapshot(id);\n    " + type + " " + item + " = snapshot.item();\n"
        : "    " + type + " " + item + " = found(id, repository.find(id));\n";
    return "\n  public " + type + " " + method(action) + "(String id"
        + (takesInput(action) ? ", " + inputType(action.segment()) + " " + input() : "") + ") {\n"
        + hook("usecase", "before", action, "id")
        + load
        + "    if (" + allowed + ") {\n      throw "
        + (http ? "new ResponseStatusException(HttpStatus.CONFLICT, " : "new IllegalStateException(")
        + "\"'" + action.segment() + "' is not allowed in state '\" + " + current + ".text() + \"'\");\n    }\n"
        + changed(action, write)
        + "  }\n";
  }

  private boolean managesOutputs() {
    return !resource.managedOutputs().isEmpty();
  }

  private RuleBinding binding(Operation<?, ?> operation) {
    String name = resource.hookNames().get("usecase.before" + operation);
    return name == null ? null : resource.ruleBindings().get(name);
  }

  private boolean handwrittenBefore(Operation<?, ?> operation) {
    return resource.hookNames().containsKey("usecase.before" + operation) && binding(operation) == null;
  }

  private String approvalReference(Operation<?, ?> operation) {
    return approvalMethod(operation, "::");
  }

  private String approvalMethod(Operation<?, ?> operation, String separator) {
    return binding(operation) == null ? type + "Repository" + separator + "ensureManaged"
        : hookType(resource.hookNames().get("usecase.before" + operation)) + separator + "ensureApproved";
  }

  private String restoreManaged(String id, String existing) {
    return "    " + item + " = " + create(type, fields.values(), field ->
        field.name().equals("id") ? id : resource.managedOutputs().contains(field.name())
            ? existing == null ? "null" : existing + "." + field.name() + "()" : item + "." + field.name() + "()") + ";\n";
  }

  private String initialState(Field state) {
    return state.type() + "." + Names.constant(state.schema().path("default").asText());
  }

  /** The end of a method that stores the item: store, then hook and message if there are any, then return. */
  private String changed(Operation<?, ?> operation, String call) {
    String after = after(operation);
    return after.isEmpty() ? "    return " + call + ";\n"
        : "    " + item + " = " + call + ";\n" + after + "    return " + item + ";\n";
  }

  private String after(Operation<?, ?> operation) {
    String channel = resource.send().get(operation);
    return hook("usecase", "after", operation, item)
        + (channel == null ? "" : "    sender." + Names.variable(channel) + "(" + item + ");\n");
  }

  // Driven adapters

  private boolean finds() {
    return has(Operation.READ) || has(Operation.DELETE) || operations.stream().anyMatch(o -> o.action)
        || has(Operation.UPDATE) && readsBeforeUpdate();
  }

  /** What is read-only keeps its value, and hooks of the store may want to see the item. */
  private boolean readsBeforeUpdate() {
    return fields.values().stream().anyMatch(field -> field.readOnly() && !field.name().equals("id"))
        || resource.hookNames().containsKey("driven.beforeRead") || resource.hookNames().containsKey("driven.afterRead");
  }

  private String ownRepository() {
    StringBuilder methods = new StringBuilder();
    if (has(Operation.LIST)) methods.append("\n  Page<").append(type).append("> findAll(").append(searches ? type + "Search search" : "").append(");\n");
    if (finds()) methods.append("\n  Optional<").append(type).append("> find(String id);\n");
    if (has(Operation.CREATE)) methods.append("\n  ").append(type).append(" insert(").append(type).append(" ").append(item).append(");\n");
    if (hasActions()) {
      methods.append("\n  /** Stores the item if it still is in the expected state, and throws otherwise. */\n  ").append(type).append(" update(")
          .append(type).append(" ").append(item).append(", ").append(fields.get(resource.state()).type()).append(" expected);\n");
    }
    if (has(Operation.UPDATE)) methods.append("\n  /** Empty if there is no such item. */\n  Optional<").append(type).append("> update(").append(type).append(" ").append(item).append(");\n");
    if (has(Operation.DELETE)) methods.append("\n  void delete(String id);\n");
    return "/** The weave file replaces this part by '" + Names.comment(resource.delegates().driven()) + "'. The application provides it as a bean. */\n"
        + "public interface " + type + "Repository {" + methods + "}\n";
  }

  private String repository() {
    needed.clear();
    String table = "\"" + resource.table() + "\"";
    StringBuilder methods = new StringBuilder();
    if (has(Operation.LIST)) methods.append(findAll());
    if (finds()) {
      String after = resource.hookNames().get("driven.afterRead");
      methods.append("\n  Optional<").append(type).append("> find(String id) {\n").append(hook("driven", "before", Operation.READ, "id"))
          .append("    return jdbc.sql(\"\"\"\n        select * from ").append(table).append(" where ").append(column("id"))
          .append(" = :id\"\"\")\n        .param(\"id\", id)\n        .query(").append(type).append("Repository::map)\n        .optional()");
      if (after != null) {
        hook("driven", "after", Operation.READ, item);
        methods.append("\n        .map(").append(hookVariable(after)).append("::apply)");
      }
      methods.append(";\n  }\n");
    }
    if (resource.requiresRevision()) {
      methods.append(snapshot(table));
    }
    if (has(Operation.CREATE)) {
      methods.append("\n  ").append(type).append(" insert(").append(type).append(" ").append(item).append(") {\n");
      if (managesOutputs()) methods.append("    ").append(type).append(" approved = ").append(item).append(";\n");
      methods.append(hook("driven", "before", Operation.CREATE, item));
      if (managesOutputs()) {
        methods.append("    ").append(approvalMethod(Operation.CREATE, ".")).append("(approved, ").append(item).append(");\n");
      }
      methods.append("    jdbc.sql(\"\"\"\n        insert into ").append(table).append(" (")
          .append(fields.keySet().stream().map(this::column).collect(joining(", ")));
      if (resource.requiresRevision()) methods.append(", ").append(revisionColumn());
      methods.append(")\n        values (")
          .append(fields.keySet().stream().map(name -> ":" + name).collect(joining(", ")));
      if (resource.requiresRevision()) methods.append(", :").append(revisionParameter("new"));
      methods.append(")\"\"\")\n").append(bound());
      if (resource.requiresRevision()) methods.append(bindRevision());
      methods.append("        .update();\n").append(hook("driven", "after", Operation.CREATE, item))
          .append("    return ").append(item).append(";\n  }\n");
    }
    if (resource.requiresRevision() && (has(Operation.UPDATE) || managesOutputs() && hasActions())) {
      methods.append(update(table, Condition.REVISION));
    } else if (has(Operation.UPDATE)) {
      methods.append(update(table, Condition.NONE));
    }
    if (hasActions() && !managesOutputs()) methods.append(update(table, Condition.STATE));
    if (managesOutputs() && (hasActions() || has(Operation.CREATE) && binding(Operation.CREATE) == null
        || has(Operation.UPDATE) && binding(Operation.UPDATE) == null)) {
      Set<String> protectedFields = new LinkedHashSet<>(resource.managedOutputs());
      protectedFields.add("id");
      methods.append(RuleCode.approval("ensureManaged", type, protectedFields, fields, http));
    }
    if (has(Operation.DELETE)) {
      methods.append("\n  void delete(String id) {\n").append(hook("driven", "before", Operation.DELETE, "id"))
          .append("    jdbc.sql(\"\"\"\n        delete from ").append(table).append(" where ").append(column("id"))
          .append(" = :id\"\"\")\n        .param(\"id\", id)\n        .update();\n")
          .append(hook("driven", "after", Operation.DELETE, "id")).append("  }\n");
    }
    if (methods.indexOf("::map)") >= 0 || resource.requiresRevision()) {
      methods.append("\n  private static ").append(type).append(" map(ResultSet row, int number) throws SQLException {\n    return ")
          .append(create(type, fields.values(), this::fromRow)).append(";\n  }\n");
    }
    return "@Repository\n" + classWith(type + "Repository", dependencies("JdbcClient", "jdbc"), methods);
  }

  /** Reads the item and private revision together, from the authoritative SQL row. */
  private String snapshot(String table) {
    String snapshotType = type + "Snapshot";
    return "\n  record " + snapshotType + "(" + type + " item, String revision) {}\n"
        + "\n  " + snapshotType + " snapshot(String id) {\n"
        + "    return jdbc.sql(\"\"\"\n        select * from " + table + " where " + column("id")
        + " = :id\"\"\")\n        .param(\"id\", id)\n"
        + "        .query((row, number) -> new " + snapshotType + "(map(row, number), row.getString("
        + Names.string(Resource.REVISION_COLUMN) + ")))\n        .optional()\n        .orElseThrow(() -> "
        + (http ? "new ResponseStatusException(HttpStatus.NOT_FOUND, " : "new NoSuchElementException(")
        + "\"No item with id \" + id));\n  }\n";
  }

  /** What has to be true of the stored item, so that an update may replace it. */
  private enum Condition { NONE, REVISION, STATE }

  private boolean hasActions() {
    return operations.stream().anyMatch(operation -> operation.action);
  }

  private String update(String table, Condition condition) {
    boolean conditional = condition == Condition.REVISION;
    StringBuilder method = new StringBuilder("\n");
    if (conditional) {
      method.append("  ").append(type).append(" update(").append(type).append(" ").append(item)
          .append(", ").append(type).append("Snapshot snapshot");
      if (managesOutputs()) {
        method.append(", BiConsumer<").append(type).append(", ").append(type).append("> checkApproval");
      }
      method.append(") {\n")
          .append("    if (!Objects.equals(snapshot.item().id(), ").append(item).append(".id())) throw ")
          .append(http ? "new ResponseStatusException(HttpStatus.CONFLICT, " : "new IllegalStateException(")
          .append("\"The proposal changed identity after the snapshot\");\n    ").append(type)
          .append(" approved = ").append(item).append(";\n");
    } else if (condition == Condition.STATE) {
      method.append("  ").append(type).append(" update(").append(type).append(" ").append(item).append(", ")
          .append(fields.get(resource.state()).type()).append(" expected) {\n");
    } else {
      method.append("  /** Empty if there is no such item. */\n  Optional<").append(type).append("> update(")
          .append(type).append(" ").append(item).append(") {\n");
    }
    method.append(hook("driven", "before", Operation.UPDATE, item));
    if (conditional) {
      String check = managesOutputs() ? "checkApproval.accept" : approvalMethod(Operation.UPDATE, ".");
      method.append("    ").append(check).append("(approved, ").append(item).append(");\n");
    }
    method.append("    int updated = jdbc.sql(\"\"\"\n        update ").append(table).append("\n        set ")
        .append(fields.keySet().stream().filter(name -> !name.equals("id"))
            .map(name -> column(name) + " = :" + name).collect(joining(", ")));
    if (resource.requiresRevision()) {
      method.append(fields.size() > 1 ? ", " : "").append(revisionColumn()).append(" = :").append(revisionParameter("new"));
    }
    method.append("\n        where ").append(column("id")).append(" = :id");
    if (conditional) {
      method.append(" and ").append(revisionColumn()).append(" is not distinct from :").append(revisionParameter("expected"));
    }
    if (condition == Condition.STATE) {
      method.append(" and ").append(column(resource.state())).append(" = :").append(reservedParameter("expected_state"));
    }
    method.append("\"\"\")\n").append(bound());
    if (resource.requiresRevision()) method.append(bindRevision());
    if (conditional) {
      method.append("        .param(").append(Names.string(revisionParameter("expected")))
          .append(", snapshot.revision(), java.sql.Types.VARCHAR)\n");
    }
    if (condition == Condition.STATE) {
      method.append("        .param(").append(Names.string(reservedParameter("expected_state"))).append(", expected.text())\n");
    }
    method.append("        .update();\n");
    if (condition != Condition.NONE) {
      method.append("    if (updated == 0) throw ")
          .append(http ? "new ResponseStatusException(HttpStatus.CONFLICT, " : "new IllegalStateException(")
          .append(conditional ? "\"The stored item changed after rule approval\");\n" : "\"The stored item changed before the write\");\n");
    } else {
      method.append("    if (updated == 0) return Optional.empty();\n");
    }
    method.append(hook("driven", "after", Operation.UPDATE, item));
    return method.append("    return ").append(condition != Condition.NONE ? item : "Optional.of(" + item + ")")
        .append(";\n  }\n").toString();
  }

  private String revisionColumn() {
    return "\"" + Resource.REVISION_COLUMN + "\"";
  }

  private String revisionParameter(String kind) {
    return reservedParameter(kind + "_revision");
  }

  private String reservedParameter(String kind) {
    String name = "__hexagon_" + kind;
    while (fields.containsKey(name)) name += "_";
    return name;
  }

  private String bindRevision() {
    return "        .param(" + Names.string(revisionParameter("new")) + ", UUID.randomUUID().toString())\n";
  }

  private String findAll() {
    String table = "\"" + resource.table() + "\"";
    String signature = "\n  Page<" + type + "> findAll(" + (searches ? type + "Search search" : "") + ") {\n"
        + hook("driven", "before", Operation.LIST, "search");
    String after = hook("driven", "after", Operation.LIST, "page");
    if (!searches) {
      return signature + "    List<" + type + "> items = jdbc.sql(\"\"\"\n        select * from " + table + " order by " + column("id")
          + "\n        \"\"\")\n        .query(" + type + "Repository::map)\n        .list();\n"
          + returned("Page<" + type + ">", "page", "new Page<>(items, items.size())", after) + "  }\n";
    }
    StringBuilder body = new StringBuilder(signature)
        .append("    List<String> conditions = new ArrayList<>();\n    Map<String, Object> parameters = new HashMap<>();\n");
    String query = resource.hookNames().get(Hook.Point.QUERY);
    if (query != null) {
      use(Hook.Point.QUERY, query, Kind.QUERY);
      body.append("    ").append(hookVariable(query)).append(".apply(search, conditions, parameters);\n");
    }
    for (Field parameter : parameters.values()) {
      String name = parameter.name();
      if (Set.of(SearchParameters.SORT, SearchParameters.LIMIT, SearchParameters.OFFSET).contains(name)) continue;
      String condition;
      if (name.equals(SearchParameters.TEXT)) {
        condition = SearchParameters.searchable(resource.properties()).stream()
            .map(property -> "position(lower(:q) in lower(" + column(property) + ")) > 0").collect(joining("\n          or "));
      } else if (fields.containsKey(name)) {
        condition = column(name) + " = :" + name;
      } else {
        if (query == null) problems.add(resource.path() + ": parameter '" + name + "' needs the hook " + Hook.Point.QUERY + " in the readable code");
        continue;
      }
      body.append("    if (search.").append(name).append("() != null) {\n      conditions.add(\"\"\"\n          ").append(condition)
          .append("\"\"\");\n      parameters.put(\"").append(name).append("\", search.").append(name).append("()")
          .append(parameter.enumeration() ? ".text()" : "").append(");\n    }\n");
    }
    body.append("    String from = \" from ").append(table.replace("\"", "\\\"")).append("\"\n")
        .append("        + (conditions.isEmpty() ? \"\" : \" where (\" + String.join(\") and (\", conditions) + \")\");\n")
        .append("    long total = jdbc.sql(\"select count(*)\" + from).params(parameters).query(Long.class).single();\n\n");
    // Pages are only reliable if the order is unambiguous, so the id always has the last word.
    String id = column("id").replace("\"", "\\\"");
    Field sort = parameters.get(SearchParameters.SORT);
    if (sort == null) {
      body.append("    String sql = \"select *\" + from + \" order by ").append(id).append("\";\n");
    } else {
      body.append("    String order = search.sort() == null ? \"\" : switch (search.sort()) {\n");
      sort.schema().path("enum").forEach(value -> body.append("      case ").append(Names.string(value.asText())).append(" -> \"")
          .append(column(SearchParameters.sortProperty(value.asText())).replace("\"", "\\\""))
          .append(value.asText().startsWith("-") ? " desc" : "").append(", \";\n"));
      body.append("      default -> throw new IllegalArgumentException(search.sort());\n    };\n")
          .append("    String sql = \"select *\" + from + \" order by \" + order + \"").append(id).append("\";\n");
    }
    page(body, SearchParameters.OFFSET, " offset :offset rows");
    page(body, SearchParameters.LIMIT, " fetch next :limit rows only");
    return body.append("    List<").append(type).append("> items = jdbc.sql(sql).params(parameters).query(").append(type).append("Repository::map).list();\n")
        .append(returned("Page<" + type + ">", "page", "new Page<>(items, total)", after)).append("  }\n").toString();
  }

  private void page(StringBuilder body, String name, String sql) {
    if (!parameters.containsKey(name)) return;
    body.append("    if (search.").append(name).append("() != null) {\n      sql += \"").append(sql)
        .append("\";\n      parameters.put(\"").append(name).append("\", search.").append(name).append("());\n    }\n");
  }

  private String bound() {
    return fields.values().stream().map(field -> {
      String value = item + "." + field.name() + "()";
      return "        .param(\"" + field.name() + "\", " + (field.enumeration() ? text(field, value) : value) + ")\n";
    }).collect(joining());
  }

  private static String text(Field field, String value) {
    return field.required() && !field.readOnly() ? value + ".text()" : value + " == null ? null : " + value + ".text()";
  }

  private String fromRow(Field field) {
    String column = Names.string(resource.columns().get(field.name()));
    if (field.enumeration()) {
      String value = "row.getString(" + column + ")";
      return field.required() && !field.readOnly() ? field.type() + ".of(" + value + ")"
          : value + " == null ? null : " + field.type() + ".of(" + value + ")";
    }
    return switch (field.type()) {
      case "Long", "Boolean" -> "row.getObject(" + column + ", " + field.type() + ".class)";
      case "BigDecimal" -> "row.getBigDecimal(" + column + ")";
      default -> "row.getString(" + column + ")";
    };
  }

  private String sender() {
    StringBuilder methods = new StringBuilder();
    new TreeSet<>(resource.send().values()).forEach(channel -> {
      Map<String, Field> message = message(channel);
      methods.append("\n  void ").append(Names.variable(channel)).append("(").append(type).append(" ").append(item).append(") {\n    broker.publish(")
          .append(Names.string(channel)).append(", ").append(create(messageType(channel), message.values(), sent -> {
            Field field = fields.get(sent.name());
            if (field == null || sent.required() && !field.required() && !field.name().equals("id")) {
              if (sent.required()) problems.add(resource.path() + ": the message on '" + channel + "' needs '" + sent.name() + "', which an item may not have");
              if (field == null) return "null";
            }
            String value = item + "." + field.name() + "()";
            return field.enumeration() ? text(field, value) : value;
          })).append(");\n  }\n");
    });
    return "/** Tells others what has happened. */\n@Component\n"
        + classWith(type + "Sender", new LinkedHashMap<>(Map.of("broker", "MessageBroker")), methods);
  }

  // Messages

  private String messageType(String channel) {
    String name = Names.type(channel, "Message");
    return name.equals(type) ? name + "Message" : name;
  }

  /** The fields of the message on a channel. Its record is written along the way. */
  private Map<String, Field> message(String channel) {
    JsonNode payload = channels.get(channel).payload();
    Set<String> required = new TreeSet<>();
    payload.path("required").forEach(name -> required.add(name.asText()));
    Map<String, Field> message = new LinkedHashMap<>();
    payload.path("properties").properties().forEach(property -> message.put(property.getKey(), Field.of(
        channel, property.getKey(), property.getValue(), required.contains(property.getKey()), null, problems)));
    if (message.isEmpty()) problems.add(channel + ": the generator needs the properties of the message");
    boolean open = payload.path("additionalProperties").asBoolean(true);
    checkSchema(channel, payload, true);
    if (!Names.valid(messageType(channel))) problems.add(channel + ": the channel has no name in Java");
    add(messageType(channel), "/** The message on " + Names.comment(channel) + ". */\n"
        + (open ? "@JsonIgnoreProperties(ignoreUnknown = true)\n" : "") + "public record " + messageType(channel) + "(\n"
        + message.values().stream().map(field -> "    " + component(field, field.required())).collect(joining(",\n")) + ") {}\n");
    return message;
  }

  // Hooks

  private String hook(String name, Kind kind) {
    String points = resource.hookNames().entrySet().stream().filter(hook -> hook.getValue().equals(name))
        .map(Map.Entry::getKey).sorted().collect(joining(" and "));
    String what = switch (kind) {
      case ITEM -> type + " apply(" + type + " " + item + ")";
      case ID -> "String apply(String id)";
      case SEARCH -> type + "Search apply(" + type + "Search search)";
      case PAGE -> "Page<" + type + "> apply(Page<" + type + "> page)";
      case QUERY -> "void apply(" + type + "Search search, List<String> conditions, Map<String, Object> parameters)";
    };
    return "/** The hook for " + points + " of " + Names.comment(resource.path()) + ". The application provides it as a bean. */\n"
        + "@FunctionalInterface\npublic interface " + hookType(name) + " {\n"
        + (kind == Kind.QUERY ? "  /** Adds SQL conditions, and the values for their named parameters. */\n"
            : "  /** Returns what the call goes on with, or throws to end it. */\n")
        + "  " + what + ";\n}\n";
  }

  /** The statement that runs a hook on a variable, or nothing if the weave file has none at this point. */
  private String hook(String layer, String phase, Operation<?, ?> operation, String variable) {
    String key = layer + "." + phase + operation;
    String name = resource.hookNames().get(key);
    if (name == null) return "";
    if (resource.ruleBindings().containsKey(name)) {
      placed.add(key);
      RuleBinding binding = resource.ruleBindings().get(name);
      return "    " + (binding.hasOutputs() ? variable + " = " : "") + hookType(name) + ".check(" + variable
          + (binding.usesStored() ? ", existing" : "") + ");\n";
    }
    boolean before = phase.equals("before");
    boolean carriesItem = operation == Operation.CREATE || operation == Operation.UPDATE;
    use(key, name, operation == Operation.LIST ? (before ? Kind.SEARCH : Kind.PAGE)
        : before && !carriesItem || key.equals("driven.afterDelete") ? Kind.ID : Kind.ITEM);
    return "    " + variable + " = " + hookVariable(name) + ".apply(" + variable + ");\n";
  }

  private static String hookType(String name) {
    return Names.type(name, "Hook");
  }

  /** Neither one of the names in the code nor the item itself. */
  private String hookVariable(String name) {
    String variable = Names.variable(name, "Hook");
    return variable.equals(item) || parameters.containsKey(variable) || Set.of("snapshot", "approved", "input", "given", "expected").contains(variable)
        ? variable + "Hook" : variable;
  }

  private void use(String key, String name, Kind kind) {
    placed.add(key);
    needed.add(name);
    Kind other = hooks.put(name, kind);
    if (other != null && other != kind) {
      problems.add(resource.path() + ": the hook '" + name + "' is used at points with different types");
    }
  }

  /** Hook, call, hook, return. */
  private String called(String layer, Operation<?, ?> operation, String input, String call) {
    return hook(layer, "before", operation, input)
        + returned(input.equals(item) ? "" : type, item, call, hook(layer, "after", operation, item));
  }

  /** The same for a call whose result only the hook needs. */
  private String statement(String layer, Operation<?, ?> operation, String input, String call) {
    String after = hook(layer, "after", operation, item);
    return hook(layer, "before", operation, input) + "    "
        + (after.isEmpty() ? "" : (input.equals(item) ? "" : type + " ") + item + " = ") + call + ";\n" + after;
  }

  private static String returned(String declared, String variable, String value, String after) {
    return after.isEmpty() ? "    return " + value + ";\n"
        : "    " + (declared.isEmpty() ? "" : declared + " ") + variable + " = " + value + ";\n" + after + "    return " + variable + ";\n";
  }

  // The form of a class

  private static Map<String, String> dependencies(String type, String name) {
    Map<String, String> dependencies = new LinkedHashMap<>();
    dependencies.put(name, type);
    return dependencies;
  }

  private String classWith(String name, Map<String, String> dependencies, CharSequence methods) {
    return classWith(name, dependencies, "", "", methods);
  }

  private String classWith(
      String name, Map<String, String> dependencies, String more, CharSequence start, CharSequence methods) {
    Map<String, String> all = new LinkedHashMap<>(dependencies);
    if (!name.endsWith("Sender")) needed.forEach(hook -> all.put(hookVariable(hook), hookType(hook)));
    StringBuilder body = new StringBuilder("class " + name + " {\n");
    all.forEach((variable, type) -> body.append("  private final ").append(type).append(" ").append(variable).append(";\n"));
    body.append("\n  ").append(name).append("(").append(more)
        .append(all.entrySet().stream().map(d -> d.getValue() + " " + d.getKey()).collect(joining(", "))).append(") {\n");
    all.keySet().forEach(variable -> body.append("    this.").append(variable).append(" = ").append(variable).append(";\n"));
    return body.append(start).append("  }\n").append(methods).append("}\n").toString();
  }

  private static String create(String type, Iterable<Field> fields, Function<Field, String> value) {
    List<String> values = new ArrayList<>();
    fields.forEach(field -> values.add(value.apply(field)));
    String line = "new " + type + "(" + String.join(", ", values) + ")";
    return line.length() <= 90 ? line : "new " + type + "(\n        " + String.join(",\n        ", values) + ")";
  }

  private String column(String property) {
    return "\"" + resource.columns().get(property) + "\"";
  }

  /** A word that Java has taken, such as return, gets the item added: returnLoan. */
  private String method(Operation<?, ?> action) {
    String name = action.segment();
    boolean taken = SourceVersion.isKeyword(name) || Set.of("list", "get", "create", "update", "delete", "found").contains(name);
    return taken ? name + type : name;
  }

  private boolean has(Operation<?, ?> operation) {
    return operations.contains(operation);
  }

  private boolean offers(Operation<?, ?> operation) {
    return resource.operations().contains(operation);
  }
}
