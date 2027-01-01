package cloud.debraighter.hexagon.rest;

import cloud.debraighter.hexagon.Aspect;
import cloud.debraighter.hexagon.Call;
import cloud.debraighter.hexagon.Hook;
import cloud.debraighter.hexagon.Operation;
import cloud.debraighter.hexagon.Page;
import cloud.debraighter.hexagon.Part;
import cloud.debraighter.hexagon.Person;
import cloud.debraighter.hexagon.Problem;
import cloud.debraighter.hexagon.Query;
import cloud.debraighter.hexagon.Registry;
import cloud.debraighter.hexagon.Resource;
import cloud.debraighter.hexagon.Tags;
import cloud.debraighter.hexagon.Together;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.networknt.schema.JsonSchema;
import com.networknt.schema.JsonSchemaFactory;
import com.networknt.schema.SchemaValidatorsConfig;
import com.networknt.schema.ValidationMessage;
import java.math.BigDecimal;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** The driving adapter for every resource, speaking REST: check the call against the contract and hand it on. */
public class RestDelegate extends Part {
  /** Schemas of 2020-12 with networknt's formats, but for those whose checks grow beyond the length of a text. */
  private static final JsonSchemaFactory SCHEMAS = LinearFormats.schemaFactory();
  private final Part useCase;
  private final JsonSchema requestSchema;
  private final JsonSchema parameterSchema;
  private final Map<String, ObjectNode> declaredParameters = new HashMap<>();
  private final Map<String, JsonSchema> inputSchemas = new HashMap<>();
  private final Map<String, JsonSchema> togetherSchemas = new HashMap<>();

  public RestDelegate(Resource resource, Part useCase) {
    super(resource, Hook.Layer.DRIVING);
    this.useCase = useCase;
    this.requestSchema = requestSchema(resource.schema(), resource.properties(), resource.managedOutputs());
    this.parameterSchema = parameterSchema(resource);
    resource.parameters().forEach((name, parameter) -> {
      if (parameter.path("schema") instanceof ObjectNode declared) declaredParameters.put(name, declared);
    });
    resource.actions().forEach((action, transition) -> {
      Resource.Input input = transition.input();
      if (input != null) inputSchemas.put(action, requestSchema(input.schema(), input.properties(), Set.of()));
      if (transition.together() != null) {
        Resource.Input all = transition.together().input();
        togetherSchemas.put(action, requestSchema(all.schema(), all.properties(), Set.of()));
      }
    });
  }

  public static Aspect aspect() {
    return registry -> registry.driving(Registry.REST, RestDelegate::new);
  }

  @Override
  protected void list(Call<Query, Page> call) {
    call.input(new Query(parameters(call.input().parameters())));
    useCase.handle(call);
  }

  @Override
  protected void create(Call<ObjectNode, ObjectNode> call) {
    call.input(item(call.input()));
    useCase.handle(call);
  }

  @Override
  protected void read(Call<String, ObjectNode> call) {
    useCase.handle(call);
  }

  /** The id comes from the path, so it survives although clients may not set it. */
  @Override
  protected void update(Call<ObjectNode, ObjectNode> call) {
    String id = call.input().path("id").asText();
    call.input(item(call.input()).put("id", id));
    checkCondition(call);
    useCase.handle(call);
  }

  @Override
  protected void delete(Call<String, ObjectNode> call) {
    checkCondition(call);
    useCase.handle(call);
  }

  @Override
  protected void act(Call<String, ObjectNode> call) {
    if (call.arguments() != null) checkInput(call.operation().segment(), call.arguments());
    checkCondition(call);
    useCase.handle(call);
  }

  private void checkInput(String action, ObjectNode given) {
    Resource.Input input = resource.actions().get(action).input();
    if (input != null) check(input, inputSchemas.get(action), given);
  }

  private static void check(Resource.Input input, JsonSchema schema, ObjectNode given) {
    Numbers.check(given, input.properties(), input.schema(), true);
    check(schema, given, true);
  }

  /**
   * The calls that do an action with several items, one for each in the order of the body, once the contract accepts
   * it. Each write builds on the item as the action has read it, so the caller need not know its version.
   */
  List<Call<String, ObjectNode>> calls(Together together, ObjectNode body, Person person) {
    String action = together.operation().segment();
    check(together.input(), togetherSchemas.get(action), body);
    Resource.Input input = resource.actions().get(action).input();
    ObjectNode given = body.deepCopy();
    given.remove(Together.IDS);
    boolean gives = input != null && (input.required() || !given.isEmpty());
    if (gives) checkInput(action, given);
    Tags any = resource.versioning().expected() ? new Tags(List.of(), true) : null;
    return Together.ids(body).stream().map(id -> {
      Call<String, ObjectNode> call = Call.of(Operation.action(action), id).expected(any).person(person);
      if (gives) call.arguments(given.deepCopy());
      return call;
    }).toList();
  }

  /** Without the header, the caller could overwrite a change without having seen it. */
  private void checkCondition(Call<?, ?> call) {
    if (call.expected() == null && resource.versioning().expected()) {
      throw new Problem(428, "Read the item first, and send its ETag in the header If-Match");
    }
  }

  /** Everything the contract says about query parameters: names, types, limits and defaults. */
  private ObjectNode parameters(ObjectNode query) {
    query.fieldNames().forEachRemaining(name -> {
      if (!resource.parameters().containsKey(name)) {
        throw Problem.invalid("The contract has no query parameter '" + name + "'");
      }
    });
    ObjectNode parameters = JsonNodeFactory.instance.objectNode();
    resource.parameters().forEach((name, parameter) -> {
      JsonNode given = query.get(name);
      JsonNode schema = parameter.path("schema");
      if (given != null) {
        // What arrives over HTTP is text. A hook may already have put in a typed value.
        parameters.set(name, given.isTextual() ? value(name, schema.path("type").asText(), given.asText()) : given);
      } else if (schema.has("default")) {
        parameters.set(name, schema.path("default"));
      } else if (parameter.path("required").asBoolean()) {
        throw Problem.invalid(name, "is required");
      }
    });
    Numbers.check(parameters, declaredParameters, resource.schema(), false);
    check(parameterSchema, parameters, false);
    return parameters;
  }

  private static JsonNode value(String name, String type, String text) {
    JsonNodeFactory json = JsonNodeFactory.instance;
    try {
      return switch (type) {
        case "integer" -> json.numberNode(Long.parseLong(text));
        case "number" -> json.numberNode(new BigDecimal(text));
        case "boolean" -> switch (text) {
          case "true" -> json.booleanNode(true);
          case "false" -> json.booleanNode(false);
          default -> throw new NumberFormatException();
        };
        default -> json.textNode(text);
      };
    } catch (NumberFormatException e) {
      throw Problem.invalid(name, "must be of type " + type);
    }
  }

  /** @param body whether a mistake has a place in the body of the request */
  private static void check(JsonSchema schema, JsonNode value, boolean body) {
    var messages = schema.validate(value);
    if (!messages.isEmpty()) {
      throw new Problem(400,
          messages.stream().map(ValidationMessage::getMessage).sorted().collect(Collectors.joining("; ")),
          messages.stream().filter(message -> property(message) != null)
              .map(message -> new Problem.Error(property(message), message.getError(), body ? at(message) : null))
              .sorted(Comparator.comparing(Problem.Error::property)
                  .thenComparing(Problem.Error::at, Comparator.nullsFirst(Comparator.naturalOrder())).thenComparing(Problem.Error::message)).toList());
    }
  }

  /** The property of the item, also if the mistake lies somewhere inside it. */
  private static String property(ValidationMessage message) {
    var location = message.getInstanceLocation();
    return location.getNameCount() == 0 ? message.getProperty() : location.getName(0);
  }

  /** A missing or an unknown property is reported at the object that should or should not have it. */
  private static String at(ValidationMessage message) {
    var location = message.getInstanceLocation();
    StringBuilder at = new StringBuilder();
    for (int i = 0; i < location.getNameCount(); i++) at.append('/').append(Numbers.escaped(location.getName(i)));
    // Of a property that asks for another one, the message names the one that is there.
    boolean isPlace = message.getProperty() != null && !"dependentRequired".equals(message.getType());
    if (isPlace) at.append('/').append(Numbers.escaped(message.getProperty()));
    return at.toString();
  }

  private ObjectNode item(JsonNode body) {
    if (body instanceof ObjectNode given) Numbers.check(given, resource.properties(), resource.schema(), true);
    check(requestSchema, body, true);
    ObjectNode item = body.deepCopy();
    // Clients may send back what they received, but read-only values are not theirs to set.
    resource.properties().forEach((name, schema) -> {
      if (schema.path("readOnly").asBoolean()) item.remove(name);
    });
    return item;
  }

  /** The schema of an item or of an input as it applies to requests. */
  private static JsonSchema requestSchema(ObjectNode declared, Map<String, ObjectNode> known, Set<String> managed) {
    ObjectNode schema = declared.deepCopy();
    schema.put("type", "object");
    // OpenAPI: a required read-only property is required in responses only.
    ArrayNode required = schema.arrayNode();
    schema.path("required").forEach(name -> {
      ObjectNode property = known.get(name.asText());
      if (property == null || !property.path("readOnly").asBoolean()) required.add(name);
    });
    schema.set("required", required);
    ObjectNode properties = schema.putObject("properties");
    // Managed rule values are ignored as request inputs and validated when the rule produces them.
    known.forEach((name, property) ->
        properties.set(name, managed.contains(name) ? schema.objectNode() : within64Bits(property)));
    // Rejecting unknown fields is better than losing them silently.
    if (!schema.has("additionalProperties")) schema.put("additionalProperties", false);
    return compile(schema);
  }

  private static JsonSchema parameterSchema(Resource resource) {
    ObjectNode schema = JsonNodeFactory.instance.objectNode();
    ObjectNode properties = schema.putObject("properties");
    resource.parameters().forEach((name, parameter) -> properties.set(name,
        parameter.path("schema") instanceof ObjectNode declared ? within64Bits(declared) : parameter.path("schema")));
    schema.set("components", resource.schema().path("components"));
    return compile(schema);
  }

  /** Larger integers would be valid JSON, but no layer below could handle them. */
  private static ObjectNode within64Bits(ObjectNode property) {
    ObjectNode limited = property.deepCopy();
    if (Resource.type(property).equals("integer")) {
      if (!limited.has("minimum")) limited.put("minimum", Long.MIN_VALUE);
      if (!limited.has("maximum")) limited.put("maximum", Long.MAX_VALUE);
    }
    return limited;
  }

  private static JsonSchema compile(ObjectNode schema) {
    var config = SchemaValidatorsConfig.builder().formatAssertionsEnabled(true).build();
    return SCHEMAS.getSchema(schema, config);
  }
}
