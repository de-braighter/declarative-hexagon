package cloud.debraighter.hexagon.messages;

import cloud.debraighter.hexagon.Aspect;
import cloud.debraighter.hexagon.Call;
import cloud.debraighter.hexagon.Channels;
import cloud.debraighter.hexagon.Hook;
import cloud.debraighter.hexagon.Messaging;
import cloud.debraighter.hexagon.Operation;
import cloud.debraighter.hexagon.Part;
import cloud.debraighter.hexagon.Problem;
import cloud.debraighter.hexagon.Resource;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.networknt.schema.JsonSchema;
import com.networknt.schema.JsonSchemaFactory;
import com.networknt.schema.SpecVersion.VersionFlag;
import com.networknt.schema.ValidationMessage;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * An adapter for every resource, speaking messages. The same code serves both sides of the
 * hexagon. As a driving adapter it receives a message and calls the action it stands for. As a
 * driven adapter it sends the item after an operation. Either way the message is checked against
 * the contract.
 */
public class MessageDelegate extends Part {
  private final Broker broker;
  private final Map<String, Channels.Channel> contract;
  /** Driving: the part to call. */
  private final Part useCase;
  /** Driven: the channel to send on, by operation. */
  private final Map<Operation<?, ?>, String> channels;

  private MessageDelegate(
      Resource resource, Hook.Layer layer, Broker broker, Map<String, Channels.Channel> contract,
      Part useCase, Map<Operation<?, ?>, String> channels) {
    super(resource, layer);
    this.broker = broker;
    this.contract = contract;
    this.useCase = useCase;
    this.channels = channels;
  }

  /**
   * Receives: every message on one of the channels becomes a call. For create and update the
   * payload is the item, as far as the resource knows its properties. For delete and for an action
   * the payload names the item by its id.
   */
  private static void receive(
      Resource resource, Broker broker, Map<String, Channels.Channel> contract, Part useCase) {
    MessageDelegate delegate = new MessageDelegate(resource, Hook.Layer.DRIVING, broker, contract, useCase, Map.of());
    resource.receive().forEach((channel, action) -> broker.subscribe(channel, payload -> {
      delegate.check(channel, payload);
      if (action.equals("create")) {
        delegate.call(Operation.CREATE, delegate.known(payload));
      } else if (action.equals("update")) {
        delegate.call(Operation.UPDATE, delegate.known(payload));
      } else if (action.equals("delete")) {
        delegate.call(Operation.DELETE, payload.path("id").asText());
      } else {
        delegate.call(Operation.action(action), payload.path("id").asText());
      }
    }));
  }

  public static Aspect aspect(Broker broker) {
    return registry -> registry.messages(new Messaging() {
      @Override
      public void receive(Resource resource, Map<String, Channels.Channel> contract, Part useCases) {
        MessageDelegate.receive(resource, broker, contract, useCases);
      }

      /** Sends without the hooks of the driven part. Those belong to the store and have run by now. */
      @Override
      public Hook<Object, ObjectNode> send(
          Resource resource, Map<String, Channels.Channel> contract, Map<Operation<?, ?>, String> channels) {
        return new MessageDelegate(resource, Hook.Layer.DRIVEN, broker, contract, null, channels)::apply;
      }

      @Override
      public Hook<Object, ObjectNode> check(
          Resource resource, Map<String, Channels.Channel> contract, Map<Operation<?, ?>, String> channels) {
        MessageDelegate delegate = new MessageDelegate(resource, Hook.Layer.DRIVEN, broker, contract, null, channels);
        return call -> {
          String channel = channels.get(call.operation());
          call.addCheckBeforeWrite(item -> delegate.check(channel, delegate.payloadOf(channel, item)));
        };
      }
    });
  }

  @Override
  protected void create(Call<ObjectNode, ObjectNode> call) {
    apply(call);
  }

  @Override
  protected void update(Call<ObjectNode, ObjectNode> call) {
    apply(call);
  }

  @Override
  protected void delete(Call<String, ObjectNode> call) {
    apply(call);
  }

  @Override
  protected void act(Call<String, ObjectNode> call) {
    apply(call);
  }

  private void apply(Call<?, ObjectNode> call) {
    if (useCase != null) {
      useCase.handle(call);
    } else {
      String channel = channels.get(call.operation());
      ObjectNode payload = payloadOf(channel, call.output());
      // Checked before the write too; this check sees what the store has set itself.
      check(channel, payload);
      broker.publish(channel, payload);
    }
  }

  /** The message of an item: what its contract names, which may be less than the item. */
  private ObjectNode payloadOf(String channel, ObjectNode item) {
    JsonNode named = contract.get(channel).payload().path("properties");
    ObjectNode payload = item.deepCopy();
    if (!named.isEmpty()) payload.properties().removeIf(property -> !named.has(property.getKey()));
    return payload;
  }

  /** What the resource knows of a payload: its own properties, and of the read-only ones only the id. */
  private ObjectNode known(ObjectNode payload) {
    ObjectNode item = payload.deepCopy();
    item.properties().removeIf(property -> !property.getKey().equals("id")
        && (!resource.properties().containsKey(property.getKey())
            || resource.properties().get(property.getKey()).path("readOnly").asBoolean()));
    return item;
  }

  private void check(String channel, JsonNode payload) {
    JsonSchema schema = JsonSchemaFactory.getInstance(VersionFlag.V202012).getSchema(contract.get(channel).payload());
    var errors = schema.validate(payload);
    if (!errors.isEmpty()) {
      throw Problem.invalid(channel + ": "
          + errors.stream().map(ValidationMessage::getMessage).sorted().collect(Collectors.joining("; ")));
    }
  }
}
