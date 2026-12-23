package cloud.debraighter.hexagon.rest;

import cloud.debraighter.hexagon.Aspect;
import cloud.debraighter.hexagon.Call;
import cloud.debraighter.hexagon.Hook;
import cloud.debraighter.hexagon.Page;
import cloud.debraighter.hexagon.Part;
import cloud.debraighter.hexagon.Problem;
import cloud.debraighter.hexagon.Query;
import cloud.debraighter.hexagon.Registry;
import cloud.debraighter.hexagon.Resource;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.networknt.schema.JsonSchema;
import com.networknt.schema.JsonSchemaFactory;
import com.networknt.schema.SchemaValidatorsConfig;
import com.networknt.schema.SpecVersion.VersionFlag;
import com.networknt.schema.ValidationMessage;
import java.math.BigDecimal;
import java.util.Comparator;
import java.util.stream.Collectors;

/** The driving adapter for every resource, speaking REST: check the call against the contract and hand it on. */
public class RestDelegate extends Part {
  private final Part useCase;
  private final JsonSchema requestSchema;
  private final JsonSchema parameterSchema;

  public RestDelegate(Resource resource, Part useCase) {
    super(resource, Hook.Layer.DRIVING);
    this.useCase = useCase;
    this.requestSchema = requestSchema(resource);
    this.parameterSchema = parameterSchema(resource);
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
    useCase.handle(call);
  }

  @Override
  protected void delete(Call<String, ObjectNode> call) {
    useCase.handle(call);
  }

  @Override
  protected void act(Call<String, ObjectNode> call) {
    useCase.handle(call);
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
    check(parameterSchema, parameters);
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

  private static void check(JsonSchema schema, JsonNode value) {
    var messages = schema.validate(value);
    if (!messages.isEmpty()) {
      throw new Problem(400,
          messages.stream().map(ValidationMessage::getMessage).sorted().collect(Collectors.joining("; ")),
          messages.stream().filter(message -> property(message) != null)
              .map(message -> new Problem.Error(property(message), message.getError()))
              .sorted(Comparator.comparing(Problem.Error::property).thenComparing(Problem.Error::message)).toList());
    }
  }

  /** A missing or an unknown property is reported at the item that should or should not have it. */
  private static String property(ValidationMessage message) {
    if (message.getProperty() != null) return message.getProperty();
    var location = message.getInstanceLocation();
    return location.getNameCount() == 0 ? null : location.getName(0);
  }

  private ObjectNode item(JsonNode body) {
    check(requestSchema, body);
    ObjectNode item = body.deepCopy();
    // Clients may send back what they received, but read-only values are not theirs to set.
    resource.properties().forEach((name, schema) -> {
      if (schema.path("readOnly").asBoolean()) item.remove(name);
    });
    return item;
  }

  /** The item schema as it applies to requests. */
  private static JsonSchema requestSchema(Resource resource) {
    ObjectNode schema = resource.schema().deepCopy();
    schema.put("type", "object");
    // OpenAPI: a required read-only property is required in responses only.
    ArrayNode required = schema.arrayNode();
    schema.path("required").forEach(name -> {
      ObjectNode property = resource.properties().get(name.asText());
      if (property == null || !property.path("readOnly").asBoolean()) required.add(name);
    });
    schema.set("required", required);
    ObjectNode properties = schema.putObject("properties");
    var managed = resource.managedOutputs();
    // Managed rule values are ignored as request inputs and validated when the rule produces them.
    resource.properties().forEach((name, property) ->
        properties.set(name, managed.contains(name) ? schema.objectNode() : within64Bits(property)));
    // Rejecting unknown fields is better than losing them silently.
    if (!schema.has("additionalProperties")) schema.put("additionalProperties", false);
    return compile(schema);
  }

  private static JsonSchema parameterSchema(Resource resource) {
    ObjectNode schema = JsonNodeFactory.instance.objectNode();
    ObjectNode properties = schema.putObject("properties");
    resource.parameters().forEach((name, parameter) -> properties.set(name, parameter.path("schema")));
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
    return JsonSchemaFactory.getInstance(VersionFlag.V202012).getSchema(schema, config);
  }
}
