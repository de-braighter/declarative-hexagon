package cloud.debraighter.hexagon;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/** Reads the resources, their CRUD operations and their actions out of a plain OpenAPI document. No extensions are needed or used. */
final class Contract {
  record Entry(
      String name,
      Set<Operation<?, ?>> operations,
      ObjectNode schema,
      Map<String, ObjectNode> properties,
      Map<String, ObjectNode> parameters,
      boolean countsTotal,
      Resource.Versioning versioning,
      Map<Operation<?, ?>, Access> access,
      Map<Operation<?, ?>, String> words,
      List<String> documentTypes,
      Map<String, Resource.Input> inputs,
      Map<String, Together> togethers) {

    /**
     * The entry with every operation that a caller reaches, whether by the contract or by a message: receive creates,
     * updates and deletes through the same use cases, also where the contract does not offer the operation.
     */
    Entry reachedBy(Stream<Operation<?, ?>> received) {
      Set<Operation<?, ?>> reached = Contract.operations();
      reached.addAll(operations);
      received.forEach(reached::add);
      return new Entry(name, reached, schema, properties, parameters, countsTotal, versioning, access, words, documentTypes, inputs, togethers);
    }

    /** What is stored of an item: the entry without the totals, which each read asks anew. */
    Entry without(Set<String> totals) {
      return totals.isEmpty() ? this : new Entry(name, operations, Contract.without(schema, totals), Contract.without(properties, totals),
          parameters, countsTotal, versioning, access, words, documentTypes, inputs, togethers);
    }
  }

  static ObjectNode without(ObjectNode schema, Set<String> totals) {
    ObjectNode kept = schema.objectNode().setAll(schema);
    if (schema.path("properties") instanceof ObjectNode properties) {
      kept.set("properties", schema.objectNode().<ObjectNode>setAll(properties).remove(totals));
    }
    if (schema.path("required").isArray()) {
      ArrayNode required = schema.arrayNode();
      schema.path("required").valueStream().filter(name -> !totals.contains(name.asText())).forEach(required::add);
      kept.set("required", required);
    }
    return kept;
  }

  static Map<String, ObjectNode> without(Map<String, ObjectNode> properties, Set<String> totals) {
    Map<String, ObjectNode> kept = new LinkedHashMap<>(properties);
    kept.keySet().removeAll(totals);
    return kept;
  }

  /** An action on an item, for example /things/{id}/approve. */
  private static final Pattern ACTION = Pattern.compile("(.+)/\\{[^/{}]+}/([a-z][A-Za-z0-9]*)");

  private static final Set<String> METHODS =
      Set.of("get", "put", "post", "delete", "options", "head", "patch", "trace");

  private final JsonNode document;
  private final List<String> problems;

  private Contract(JsonNode document, List<String> problems) {
    this.document = document;
    this.problems = problems;
  }

  /** Returns the resources by collection path and adds everything that is not CRUD to problems. */
  static Map<String, Entry> read(JsonNode document, List<String> problems) {
    return new Contract(document, problems).read();
  }

  private Map<String, Entry> read() {
    Map<String, Set<Operation<?, ?>>> operations = new TreeMap<>();
    Map<String, Set<String>> schemas = new TreeMap<>();
    Map<String, Map<String, ObjectNode>> parameters = new TreeMap<>();
    Map<String, Map<String, Resource.Input>> inputs = new TreeMap<>();
    Map<String, Map<Operation<?, ?>, Access>> accesses = new TreeMap<>();
    Map<String, Set<Operation<?, ?>>> conditional = new TreeMap<>();
    Map<String, Map<Operation<?, ?>, String>> words = new TreeMap<>();
    Map<String, Map<String, Together>> togethers = new TreeMap<>();
    document.path("paths").properties().forEach(path -> {
      Together.Place place = Together.place(document, path.getKey());
      if (place != null) {
        operations.computeIfAbsent(place.collection(), key -> operations());
        Together together = together(path.getKey(), path.getValue(), place, schemas.computeIfAbsent(place.collection(), key -> new TreeSet<>()));
        if (together != null) togethers.computeIfAbsent(place.collection(), key -> new TreeMap<>()).put(place.action(), together);
        return;
      }
      Matcher action = ACTION.matcher(path.getKey());
      boolean onItem = path.getKey().matches(".+/\\{[^/{}]+}");
      String collection = action.matches() ? action.group(1)
          : onItem ? path.getKey().substring(0, path.getKey().lastIndexOf('/')) : path.getKey();
      if (collection.contains("{") || collection.length() < 2) {
        problems.add(path.getKey() + ": only paths like /things, /things/{id} and /things/{id}/action are supported");
        return;
      }
      operations.computeIfAbsent(collection, key -> operations());
      schemas.computeIfAbsent(collection, key -> new TreeSet<>());
      checkParameters(path.getKey(), path.getValue());
      if (path.getValue().has("$ref")) problems.add(path.getKey() + ": $ref is not supported here");
      path.getValue().properties().stream()
          .filter(member -> METHODS.contains(member.getKey()))
          .forEach(member -> {
            String where = member.getKey().toUpperCase() + " " + path.getKey();
            Operation<?, ?> operation = !action.matches() ? operation(member.getKey(), onItem)
                : member.getKey().equals("post") ? Operation.action(action.group(2)) : null;
            if (operation == null) {
              problems.add(where + ": neither a CRUD operation nor an action");
              return;
            }
            // A hook point such as usecase.beforeCreate, and a tool of an agent, would not know which of the two it is.
            if (operation.action && Operation.isCrud(operation.name)) {
              problems.add(where + ": an action must not have the name of a CRUD operation");
              return;
            }
            operations.get(collection).add(operation);
            Access access = access(where, member.getValue());
            if (accesses.computeIfAbsent(collection, key -> new HashMap<>()).put(operation, access) != null) {
              problems.add(where + ": another path of the contract is the same operation");
            }
            String said = words(member.getValue());
            if (!said.isEmpty()) words.computeIfAbsent(collection, key -> new HashMap<>()).put(operation, said);
            if (operation == Operation.LIST) {
              parameters.put(collection, listParameters(where, member.getValue()));
            } else {
              if (ifMatch(where, operation, member.getValue())) {
                conditional.computeIfAbsent(collection, key -> operations()).add(operation);
              }
            }
            if (operation != Operation.READ && answersTag(member.getValue(), operation)) {
              problems.add(where + ": only reading one item answers an ETag");
            }
            if (operation.action && member.getValue().has("requestBody")) {
              Resource.Input input = input(where, resolve(member.getValue().path("requestBody")));
              if (input != null) inputs.computeIfAbsent(collection, key -> new TreeMap<>()).put(operation.segment(), input);
            } else if (operation.input != ObjectNode.class && member.getValue().has("requestBody")) {
              problems.add(where + ": a request body is not supported here");
            }
            schemas.get(collection).addAll(schemas(where, operation, member.getValue()));
          });
    });

    Map<String, Entry> entries = new LinkedHashMap<>();
    operations.forEach((path, found) -> {
      Set<String> names = schemas.get(path);
      if (names.size() != 1) {
        problems.add(path + ": all operations must use the same item schema, found " + names);
        return;
      }
      String name = names.iterator().next();
      ObjectNode schema = schema(name);
      Map<String, ObjectNode> properties = properties(schema);
      if (!properties.containsKey("id") || !properties.get("id").path("readOnly").asBoolean()
          || !properties.get("id").path("type").asText().equals("string")) {
        problems.add(path + ": the item schema needs a read-only string property 'id'");
        return;
      }
      JsonNode list = resolve(document.path("paths").path(path).path("get").path("responses").path("200"));
      Set<Operation<?, ?>> changes = operations();
      found.stream().filter(Contract::changesItem).forEach(changes::add);
      Set<Operation<?, ?>> protectedOnes = conditional.getOrDefault(path, Set.of());
      Resource.Versioning versioning = new Resource.Versioning(
          found.contains(Operation.READ) && answersTag(readOf(path), Operation.READ), !protectedOnes.isEmpty());
      // One change without the condition is enough to overwrite what somebody else has done.
      changes.removeAll(protectedOnes);
      if (versioning.expected() && !changes.isEmpty()) {
        problems.add(path + ": If-Match is missing for " + changes.stream().map(Operation::segment).toList() + ", other changes need it");
      }
      if (!versioning.answered() && versioning.expected()) {
        problems.add(path + ": If-Match needs an ETag, which reading one item has to declare as a header");
      }
      entries.put(path, new Entry(name, found, schema, properties, parameters.getOrDefault(path, Map.of()),
          list.path("headers").has("X-Total-Count"), versioning, accesses.get(path),
          words.getOrDefault(path, Map.of()),
          found.contains(Operation.READ) ? documentTypes(readOf(path)) : List.of(), inputs.getOrDefault(path, Map.of()),
          togethers.getOrDefault(path, Map.of())));
    });
    return entries;
  }

  /**
   * An action with several items, such as /things/approve beside /things/{id}/approve.
   *
   * @param schemas receives the name of the item schema
   * @return null, and a problem, if its body does not do
   */
  private Together together(String path, JsonNode item, Together.Place place, Set<String> schemas) {
    checkParameters(path, item);
    if (item.has("$ref")) problems.add(path + ": $ref is not supported here");
    Together[] found = {null};
    item.properties().stream().filter(member -> METHODS.contains(member.getKey())).forEach(member -> {
      String where = member.getKey().toUpperCase() + " " + path;
      if (!member.getKey().equals("post")) {
        problems.add(where + ": an action with several items is a POST");
        return;
      }
      JsonNode node = member.getValue();
      checkParameters(where, node);
      JsonNode response = resolve(node.path("responses").path("200"));
      if (response.isMissingNode()) {
        problems.add(where + ": the contract must declare response 200");
      } else {
        Operation<?, ?> operation = Operation.together(place.action());
        if (answersTag(node, operation)) problems.add(where + ": only reading one item answers an ETag");
        name(where + " response", response, true, schemas);
      }
      Access access = access(where, node);
      Resource.Input input = input(where, resolve(node.path("requestBody")));
      if (input == null) return;
      int most = Together.most(input);
      if (most == 0) {
        problems.add(Together.wrongIds(where));
        return;
      }
      JsonNode ofOne = resolve(resolve(place.ofOne().path("requestBody")).path("content").path("application/json").path("schema"));
      String problem = Together.problem(where, place, input, properties(ofOne).keySet());
      if (problem != null) problems.add(problem);
      found[0] = new Together(Operation.together(place.action()), access, input, most);
    });
    return found[0];
  }

  /** The summary and the description of an operation as one text, or an empty one. */
  private static String words(JsonNode operation) {
    String summary = operation.path("summary").asText().strip();
    String description = operation.path("description").asText().strip();
    if (summary.isEmpty() || description.isEmpty()) return summary + description;
    return summary + (summary.matches("(?s).*[.!?]") ? " " : ". ") + description;
  }

  private Map<String, ObjectNode> properties(JsonNode schema) {
    Map<String, ObjectNode> properties = new LinkedHashMap<>();
    schema.path("properties").properties().forEach(property ->
        properties.put(property.getKey(), objectOf(resolve(property.getValue()))));
    return properties;
  }

  /** A copy of what a reference leads to; where that is nothing, or no object, the reference has been reported. */
  private ObjectNode objectOf(JsonNode node) {
    return node instanceof ObjectNode object ? object.deepCopy() : ((ObjectNode) document).objectNode();
  }

  /** What an action takes besides the id. Null, and a problem, if it is not an object with named properties. */
  private Resource.Input input(String where, JsonNode body) {
    JsonNode found = resolve(body.path("content").path("application/json").path("schema"));
    if (!(found instanceof ObjectNode declared) || !Resource.type(declared).equals("object") || declared.path("properties").isEmpty()) {
      problems.add(where + ": the request body needs an application/json schema of type object with properties");
      return null;
    }
    ObjectNode schema = declared.deepCopy();
    schema.set("components", document.path("components"));
    return new Resource.Input(schema, properties(schema), body.path("required").asBoolean());
  }

  /** An empty set that keeps operations in their usual order. */
  static Set<Operation<?, ?>> operations() {
    return new TreeSet<>(Comparator.<Operation<?, ?>>comparingInt(Operation::ordinal).thenComparing(o -> o.name));
  }

  private static Operation<?, ?> operation(String method, boolean onItem) {
    for (Operation<?, ?> operation : Operation.values()) {
      if (operation.method.equals(method) && operation.onItem == onItem) return operation;
    }
    return null;
  }

  /** The query parameters of a list operation, with their schemas resolved. */
  private Map<String, ObjectNode> listParameters(String where, JsonNode node) {
    Map<String, ObjectNode> parameters = new LinkedHashMap<>();
    for (JsonNode reference : node.path("parameters")) {
      ObjectNode parameter = objectOf(resolve(reference));
      parameter.set("schema", resolve(parameter.path("schema")));
      String name = parameter.path("name").asText();
      if (!parameter.path("in").asText().equals("query")
          || !Set.of("string", "integer", "number", "boolean")
              .contains(parameter.path("schema").path("type").asText())) {
        problems.add(where + ": parameter '" + name
            + "' is not a query parameter of type string, integer, number or boolean");
      } else {
        parameters.put(name, parameter);
      }
    }
    return parameters;
  }

  private static boolean changesItem(Operation<?, ?> operation) {
    return operation.onItem && operation != Operation.READ;
  }

  /** Whether the operation needs the header If-Match. */
  private boolean ifMatch(String where, Operation<?, ?> operation, JsonNode node) {
    boolean found = false;
    for (JsonNode reference : node.path("parameters")) {
      JsonNode parameter = resolve(reference);
      boolean condition = changesItem(operation) && parameter.path("in").asText().equals("header")
          && parameter.path("name").asText().equalsIgnoreCase("If-Match");
      if (!condition) {
        checkParameter(where, parameter);
        continue;
      }
      found = true;
      if (!parameter.path("required").asBoolean()) {
        problems.add(where + ": If-Match must be required, or a change without it overwrites everything. A caller may send *");
      }
      if (parameter.path("schema").size() != 1 || !parameter.path("schema").path("type").asText().equals("string")) {
        problems.add(where + ": the schema of If-Match must be { type: string }, because anything else has no effect");
      }
    }
    return found;
  }

  /** Who may call the operation. It inherits what the document says, and may say something else for itself. */
  private Access access(String where, JsonNode operation) {
    if (!operation.has("security")) return access(document.path("security"), "security");
    return access(operation.path("security"), where);
  }

  /** Only a real [] or {} opens an operation. What cannot be read lets nobody in, and is reported. */
  private Access access(JsonNode security, String where) {
    if (security.isMissingNode()) return Access.EVERYBODY;
    boolean readable = security.isArray();
    for (JsonNode entry : security) readable &= entry.isObject() && entry.properties().stream().allMatch(e -> isTexts(e.getValue()));
    if (!readable) {
      problem(where + ": security must be a list of entries like { signIn: [ROLE] }");
      return Access.NOBODY;
    }
    if (security.isEmpty()) return Access.EVERYBODY;
    boolean open = false;
    List<Set<String>> alternatives = new ArrayList<>();
    for (JsonNode entry : security) {
      if (entry.isEmpty()) open = true;
      if (entry.size() > 1) problem(where + ": two sign-ins at once are not supported, found " + names(entry));
      entry.properties().forEach(needed -> {
        Set<String> roles = new TreeSet<>();
        needed.getValue().forEach(role -> roles.add(role.asText()));
        checkScheme(where, needed.getKey(), !roles.isEmpty());
        alternatives.add(roles);
      });
    }
    for (Set<String> needed : alternatives) {
      alternatives.stream().filter(more -> more != needed && more.containsAll(needed)).forEach(more -> problem(where + ": "
          + more + " has no effect, because " + (needed.isEmpty() ? "every signed-in person" : needed) + " is enough"));
    }
    return new Access(open, alternatives);
  }

  private static boolean isTexts(JsonNode list) {
    boolean texts = list.isArray();
    for (JsonNode one : list) texts &= one.isTextual();
    return texts;
  }

  private void checkScheme(String where, String name, boolean namesRoles) {
    JsonNode scheme = resolve(document.path("components").path("securitySchemes").path(name));
    if (scheme.isMissingNode()) {
      problem(where + ": the contract declares no security scheme '" + name + "'");
    } else if (!scheme.path("type").asText().equals("http")) {
      problem(where + ": the security scheme '" + name + "' must be of type http, whose list may name roles");
    } else if (namesRoles && document.path("openapi").asText().startsWith("3.0")) {
      problem(where + ": OpenAPI 3.0 allows no roles here, 3.1 does");
    }
  }

  private static Set<String> names(JsonNode entry) {
    Set<String> names = new TreeSet<>();
    entry.fieldNames().forEachRemaining(names::add);
    return names;
  }

  /** What many operations inherit is told once. */
  private void problem(String text) {
    if (!problems.contains(text)) problems.add(text);
  }

  private boolean answersTag(JsonNode operation, Operation<?, ?> kind) {
    JsonNode response = resolve(operation.path("responses").path(String.valueOf(kind.status)));
    return response.path("headers").properties().stream().anyMatch(header -> header.getKey().equalsIgnoreCase("ETag"));
  }

  /** What reading one item answers beside JSON. A media type is named without its parameters, which say nothing of the form. */
  private List<String> documentTypes(JsonNode read) {
    JsonNode content = resolve(read.path("responses").path(String.valueOf(Operation.READ.status))).path("content");
    return content.properties().stream().map(type -> type.getKey().split(";")[0].strip().toLowerCase(Locale.ROOT))
        .filter(type -> !type.equals("application/json")).distinct().toList();
  }

  private JsonNode readOf(String collection) {
    return document.path("paths").properties().stream()
        .filter(path -> path.getKey().matches(Pattern.quote(collection) + "/\\{[^/{}]+}"))
        .map(path -> path.getValue().path("get")).findFirst().orElseThrow();
  }

  /** Anything else than the id in the path would be ignored, so it is reported instead. */
  private void checkParameters(String where, JsonNode node) {
    node.path("parameters").forEach(reference -> checkParameter(where, resolve(reference)));
  }

  private void checkParameter(String where, JsonNode parameter) {
    if (!parameter.path("in").asText().equals("path")) {
      problems.add(where + ": parameter '" + parameter.path("name").asText() + "' is not supported");
    }
  }

  /** The names of the item schemas an operation refers to in its request and its response. */
  private Set<String> schemas(String where, Operation<?, ?> operation, JsonNode node) {
    Set<String> names = new TreeSet<>();
    if (operation == Operation.CREATE || operation == Operation.UPDATE) {
      name(where + " request", resolve(node.path("requestBody")), false, names);
    }
    JsonNode response = node.path("responses").path(String.valueOf(operation.status));
    if (response.isMissingNode()) {
      problems.add(where + ": the contract must declare response " + operation.status);
    } else if (operation != Operation.DELETE) {
      name(where + " response", resolve(response), operation == Operation.LIST, names);
    }
    return names;
  }

  private void name(String where, JsonNode message, boolean list, Set<String> names) {
    JsonNode schema = message.path("content").path("application/json").path("schema");
    String reference = (list ? schema.path("items") : schema).path("$ref").asText();
    String prefix = "#/components/schemas/";
    if (reference.startsWith(prefix)) {
      names.add(reference.substring(prefix.length()));
    } else {
      problems.add(where + ": needs an application/json schema that refers to " + prefix + "...");
    }
  }

  private ObjectNode schema(String name) {
    JsonNode found = document.path("components").path("schemas").path(name);
    ObjectNode schema = found.isObject() ? found.deepCopy() : ((ObjectNode) document).objectNode();
    // Keeps "#/components/schemas/..." references inside the schema resolvable.
    schema.set("components", document.path("components"));
    return schema;
  }

  private JsonNode resolve(JsonNode node) {
    String reference = node.path("$ref").asText();
    return reference.startsWith("#/") ? document.at(reference.substring(1)) : node;
  }
}
