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
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * An adapter for every resource, speaking messages. The same code serves both sides of the
 * hexagon. As a driving adapter it receives a message and calls the action it stands for. As a
 * driven adapter it sends the item after an operation. Either way the message is checked against
 * the contract.
 */
public class MessageDelegate extends Part {
  private static final int FIRST_ATTEMPT = 1;
  /** What waits in this thread for other changes that are stored together with its own. */
  private static final ThreadLocal<List<Runnable>> WAITING = new ThreadLocal<>();

  private final Broker broker;
  /** Keeps the messages beside the items, or null where the items do not outlive the process. */
  private final Post post;
  private final Map<String, Channels.Channel> contract;
  /** Driving: the part to call. */
  private final Part useCase;
  /** Driven: the channel to send on, by operation. */
  private final Map<Operation<?, ?>, String> channels;

  private MessageDelegate(
      Resource resource, Hook.Layer layer, Broker broker, Post post, Map<String, Channels.Channel> contract,
      Part useCase, Map<Operation<?, ?>, String> channels) {
    super(resource, layer);
    this.broker = broker;
    this.post = post;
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
      Resource resource, String part, Broker broker, Post post, Map<String, Channels.Channel> contract, Part useCase) {
    MessageDelegate delegate = new MessageDelegate(resource, Hook.Layer.DRIVING, broker, post, contract, useCase, Map.of());
    resource.receive().forEach((channel, action) -> {
      String receiver = resource.path() + " " + action;
      broker.subscribe(new Subscription((part + " " + receiver + " " + channel).strip(), channel,
          delegate.receiver(receiver, payload -> delegate.check(channel, payload), payload -> delegate.receive(action, payload))));
    });
  }

  /** Without a post, a receiver throws what it cannot handle. */
  private Function<Delivery, Outcome> receiver(String receiver, Consumer<ObjectNode> check, Consumer<ObjectNode> call) {
    if (post != null) return new ReceiveOnce(receiver, check, call, post);
    return delivery -> {
      check.accept(delivery.message().payload());
      call.accept(delivery.message().payload());
      return Outcome.DONE;
    };
  }

  private void receive(String action, ObjectNode payload) {
    switch (action) {
      case "create" -> call(Operation.CREATE, known(payload));
      case "update" -> call(Operation.UPDATE, known(payload));
      case "delete" -> call(Operation.DELETE, payload.path("id").asText());
      default -> call(Operation.action(action), payload.path("id").asText());
    }
  }

  /** Messages that go out once the change is stored, and are lost with the process. */
  public static Aspect aspect(Broker broker) {
    return aspect("", broker, null);
  }

  /** Messages that are kept beside the items of a part, whose name is empty for the application itself. */
  public static Aspect aspect(String part, Post post) {
    return aspect(part, post.broker(), post);
  }

  private static Aspect aspect(String part, Broker broker, Post post) {
    return registry -> registry.messages(new Messaging() {
      @Override
      public void hide(Set<String> hidden) {
        broker.hide(hidden);
      }

      @Override
      public void receive(Resource resource, Map<String, Channels.Channel> contract, Part useCases) {
        MessageDelegate.receive(resource, part, broker, post, contract, useCases);
        if (post != null) post.start();
      }

      @Override
      public Part around(Resource resource, Part useCases) {
        if (post == null) return useCases;
        post.start();
        return new SendingUseCases(resource, useCases, post);
      }

      @Override
      public <T> T together(Supplier<T> changes) {
        return post == null ? sentAfter(changes) : changes.get();
      }

      /** Sends without the hooks of the driven part. Those belong to the store and have run by now. */
      @Override
      public Hook<Object, ObjectNode> send(
          Resource resource, Map<String, Channels.Channel> contract, Map<Operation<?, ?>, String> channels) {
        channels.values().forEach(broker::sendsOn);
        return new MessageDelegate(resource, Hook.Layer.DRIVEN, broker, post, contract, null, channels)::apply;
      }

      @Override
      public Hook<Object, ObjectNode> check(
          Resource resource, Map<String, Channels.Channel> contract, Map<Operation<?, ?>, String> channels) {
        MessageDelegate delegate = new MessageDelegate(resource, Hook.Layer.DRIVEN, broker, post, contract, null, channels);
        return call -> {
          String channel = channels.get(call.operation());
          call.addCheckBeforeWrite(item -> delegate.check(channel, delegate.payloadOf(channel, item)));
        };
      }
    });
  }

  /** None of several changes is told before the last one is there. */
  private static <T> T sentAfter(Supplier<T> changes) {
    List<Runnable> waiting = new ArrayList<>();
    WAITING.set(waiting);
    T done;
    try {
      done = changes.get();
    } finally {
      WAITING.remove();
    }
    waiting.forEach(Runnable::run);
    return done;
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
      Message message = new Message(UUID.randomUUID().toString(), channel, payload);
      if (post != null) {
        SendingUseCases.keep(message, post);
      } else if (WAITING.get() != null) {
        WAITING.get().add(() -> broker.publish(new Delivery(message, FIRST_ATTEMPT)));
      } else {
        broker.publish(new Delivery(message, FIRST_ATTEMPT));
      }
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
