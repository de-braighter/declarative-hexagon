package cloud.debraighter.hexagon.mcp;

import cloud.debraighter.hexagon.Door;
import cloud.debraighter.hexagon.Operation;
import cloud.debraighter.hexagon.Person;
import cloud.debraighter.hexagon.Problem;
import cloud.debraighter.hexagon.Resource;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;

/**
 * One operation of the application, as an agent finds it. Everything comes from the contract and the weave
 * file. The arguments of its own are apart from the properties of an item, so a property may be called id.
 */
final class Tool {
  private static final JsonNodeFactory JSON = JsonNodeFactory.instance;
  private static final String ID = "id";
  private static final String VERSION = "version";
  private static final String VALUES = "values";
  private static final String COMPONENTS = "#/components/";
  private static final String DEFINITIONS = "$defs";

  final String name;
  final Door.Offer offer;
  /** What the list of tools says about it. */
  final ObjectNode shown;

  /** @param together the operations that are offered at the same path, with this one */
  Tool(String name, Door.Offer offer, Set<Operation<?, ?>> together) {
    this.name = name;
    this.offer = offer;
    shown = JSON.objectNode().put("name", name).put("description", description(offer, together));
    shown.set("inputSchema", schema(offer));
    shown.set("annotations", annotations(offer.operation()));
  }

  // What it does, in words.

  private static String description(Door.Offer offer, Set<Operation<?, ?>> together) {
    Resource resource = offer.resource();
    Operation<?, ?> operation = offer.operation();
    List<String> words = new ArrayList<>();
    String said = resource.words().getOrDefault(operation, "");
    words.add(said.isEmpty() ? plain(offer) : said.matches("(?s).*[.!?]") ? said : said + ".");
    boolean versioned = resource.versioning().expected();
    if (operation == Operation.UPDATE) {
      words.add("It replaces the whole item, so give every value that has to stay.");
    } else if (operation.action) {
      Resource.Transition transition = resource.actions().get(operation.segment());
      words.add("Possible while " + resource.state() + " is " + String.join(" or ", transition.from()) + ". Afterwards it is "
          + transition.to() + ".");
    } else if (operation == Operation.READ && versioned) {
      words.add("It also answers the version, which a change of the item needs.");
    }
    if (operation == Operation.CREATE && !together.contains(Operation.DELETE)) {
      words.add("Nothing deletes it again, so create nothing only to try it out.");
    }
    // The same for everybody, so nobody learns here what others may do.
    if (operation == Operation.LIST && together.stream().anyMatch(one -> !resource.access(one).open())) {
      words.add("What has no tool here does not exist, or this person may not do it.");
    }
    if (versioned && operation.onItem && operation != Operation.READ && together.contains(Operation.READ)) words.add("Read the item first, for its version.");
    return String.join(" ", words);
  }

  private static String plain(Door.Offer offer) {
    String item = offer.resource().name();
    Operation<?, ?> operation = offer.operation();
    if (operation == Operation.LIST) return "Lists the items of " + offer.path() + " (" + item + ").";
    if (operation == Operation.CREATE) return "Creates a new item in " + offer.path() + " (" + item + ").";
    if (operation == Operation.READ) return "Reads one item of " + offer.path() + " (" + item + ").";
    if (operation == Operation.UPDATE) return "Changes one item of " + offer.path() + " (" + item + ").";
    if (operation == Operation.DELETE) return "Deletes one item of " + offer.path() + " (" + item + ").";
    return "Does '" + operation.segment() + "' with one item of " + offer.path() + " (" + item + ").";
  }

  /** So that a client can ask its person before something changes. */
  private static ObjectNode annotations(Operation<?, ?> operation) {
    ObjectNode annotations = JSON.objectNode();
    if (operation == Operation.LIST || operation == Operation.READ) return annotations.put("readOnlyHint", true).put("openWorldHint", false);
    annotations.put("readOnlyHint", false).put("destructiveHint", operation == Operation.UPDATE || operation == Operation.DELETE);
    if (operation == Operation.UPDATE || operation == Operation.DELETE) annotations.put("idempotentHint", true);
    return annotations.put("openWorldHint", false);
  }

  // What it takes.

  private static ObjectNode schema(Door.Offer offer) {
    Resource resource = offer.resource();
    Operation<?, ?> operation = offer.operation();
    ObjectNode schema = JSON.objectNode().put("type", "object");
    ObjectNode properties = schema.putObject("properties");
    ArrayNode required = JSON.arrayNode();
    if (operation.onItem) {
      properties.putObject(ID).put("type", "string").put("minLength", 1);
      required.add(ID);
    }
    if (takesVersion(offer)) {
      properties.putObject(VERSION).put("type", "string").put("description", "As reading the item has answered it");
      required.add(VERSION);
    }
    if (operation == Operation.LIST) {
      resource.parameters().forEach((name, parameter) -> {
        ObjectNode one = parameter.path("schema").isObject() ? parameter.path("schema").deepCopy() : JSON.objectNode();
        if (parameter.has("description") && !one.has("description")) one.set("description", parameter.get("description"));
        properties.set(name, one);
        if (parameter.path("required").asBoolean() && !one.has("default")) required.add(name);
      });
    } else if (operation == Operation.CREATE || operation == Operation.UPDATE) {
      properties.set(VALUES, values(resource, resource.schema(), resource.properties()));
      required.add(VALUES);
    } else if (input(offer) != null) {
      properties.set(VALUES, values(resource, input(offer).schema(), input(offer).properties()));
      if (input(offer).required()) required.add(VALUES);
    }
    if (!required.isEmpty()) schema.set("required", required);
    schema.put("additionalProperties", false);
    bundle(schema, resource.schema().path("components"));
    return schema;
  }

  private static boolean takesVersion(Door.Offer offer) {
    return offer.operation().onItem && offer.operation() != Operation.READ && offer.resource().versioning().expected();
  }

  /** What the contract lets a caller give to an action, or null. */
  private static Resource.Input input(Door.Offer offer) {
    return offer.operation().action ? offer.resource().actions().get(offer.operation().segment()).input() : null;
  }

  /** The schema of an item or of an input, without what is not the caller's to give. */
  private static ObjectNode values(Resource resource, ObjectNode declared, Map<String, ObjectNode> known) {
    ObjectNode schema = declared.deepCopy();
    schema.remove("components");
    schema.put("type", "object");
    ObjectNode properties = JSON.objectNode();
    ArrayNode required = JSON.arrayNode();
    boolean item = declared == resource.schema();
    known.forEach((name, property) -> {
      boolean own = property.path("readOnly").asBoolean() || item && resource.managedOutputs().contains(name);
      if (!own) properties.set(name, property.deepCopy());
    });
    declared.path("required").forEach(name -> {
      if (properties.has(name.asText())) required.add(name);
    });
    schema.set("properties", properties);
    if (required.isEmpty()) schema.remove("required");
    else schema.set("required", required);
    if (!schema.has("additionalProperties")) schema.put("additionalProperties", false);
    return schema;
  }

  /** Makes the schema stand alone: with the definitions that it uses, and with no others. */
  private static void bundle(ObjectNode schema, JsonNode components) {
    Map<String, JsonNode> used = new TreeMap<>();
    collect(schema, components, used);
    if (used.isEmpty()) return;
    ObjectNode definitions = schema.putObject(DEFINITIONS);
    used.forEach(definitions::set);
  }

  private static void collect(JsonNode node, JsonNode components, Map<String, JsonNode> used) {
    if (node instanceof ObjectNode object) {
      // It would ask the client for a header of the protocol, and what stands in a contract is not meant that way.
      object.remove("x-mcp-header");
      if (object.path("$ref").asText().startsWith(COMPONENTS)) {
        String[] steps = object.get("$ref").asText().substring(COMPONENTS.length()).split("/", 3);
        if (steps.length > 1) {
          String name = steps[0].equals("schemas") ? steps[1] : steps[0] + "." + steps[1];
          object.put("$ref", "#/" + DEFINITIONS + "/" + name + (steps.length > 2 ? "/" + steps[2] : ""));
          if (!used.containsKey(name)) {
            JsonNode definition = components.path(steps[0]).path(steps[1].replace("~1", "/").replace("~0", "~")).deepCopy();
            used.put(name, definition.isObject() ? definition : JSON.objectNode());
            collect(used.get(name), components, used);
          }
        }
      }
    }
    node.forEach(child -> collect(child, components, used));
  }

  // What happens when it is called.

  /** The answer of the application. Throws a {@link Problem} if it says no. */
  Door.Outcome call(Door.Calls calls, ObjectNode arguments, Person person) {
    if (offer.operation() == Operation.LIST) return calls.call(offer, null, arguments, null, person);
    // Whoever may not do it hears that first, and nothing about their arguments.
    if (offer.resource().access(offer.operation()).allows(person)) check(arguments);
    return calls.call(offer, text(arguments, ID), arguments.get(VALUES) instanceof ObjectNode values ? values : null, text(arguments, VERSION), person);
  }

  private void check(ObjectNode arguments) {
    JsonNode known = shown.path("inputSchema").path("properties");
    List<Problem.Error> errors = new ArrayList<>();
    arguments.fieldNames().forEachRemaining(name -> {
      if (known.has(name)) return;
      errors.add(new Problem.Error(name, known.path(VALUES).path("properties").has(name) ? "belongs into '" + VALUES + "'"
          : "is no argument of this tool"));
    });
    for (String name : List.of(ID, VERSION)) {
      if (known.has(name) && (!arguments.path(name).isTextual() || arguments.path(name).asText().isEmpty())) {
        errors.add(new Problem.Error(name, name.equals(VERSION) ? "is missing: read the item first, and give the version that it answers"
            : "must be a text that is not empty"));
      }
    }
    JsonNode values = arguments.get(VALUES);
    if (known.has(VALUES) && (values == null ? shown.path("inputSchema").path("required").toString().contains('"' + VALUES + '"') : !values.isObject())) {
      errors.add(new Problem.Error(VALUES, "must be an object with the properties of the contract"));
    }
    if (errors.isEmpty()) return;
    throw new Problem(400, errors.stream().map(error -> "'" + error.property() + "' " + error.message()).collect(Collectors.joining("; ")), errors);
  }

  private static String text(ObjectNode arguments, String name) {
    return arguments.path(name).isTextual() ? arguments.get(name).asText() : null;
  }
}
