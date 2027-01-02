package cloud.debraighter.hexagon.examples;

import cloud.debraighter.hexagon.Access;
import cloud.debraighter.hexagon.Channels;
import cloud.debraighter.hexagon.Declarations;
import cloud.debraighter.hexagon.ItemFiles;
import cloud.debraighter.hexagon.Operation;
import cloud.debraighter.hexagon.Groups;
import cloud.debraighter.hexagon.History;
import cloud.debraighter.hexagon.Resource;
import cloud.debraighter.hexagon.RuleBinding;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.file.Path;
import java.util.Collection;
import java.util.Comparator;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * The declarations as JSON, in the form that conformance/declarations/ holds them, so that every build can be
 * compared with the same answer. Only what a build reads from the files stands here; what a registry adds does not.
 */
final class DeclarationsModel {
  private static final JsonNodeFactory JSON = JsonNodeFactory.instance;

  private DeclarationsModel() {}

  /** @param home the folder of the weave file, against which the paths of other files are written */
  static ObjectNode of(Declarations declarations, Path home) {
    ObjectNode model = JSON.objectNode();
    model.put("title", declarations.title());
    model.put("ui", relative(home, declarations.ui()));
    model.put("documents", relative(home, declarations.documents()));
    ObjectNode parts = model.putObject("parts");
    declarations.parts().forEach((name, part) ->
        parts.putObject(name).put("use", relative(home, part.weaveFile())).put("at", part.at()));
    model.set("hide", texts(declarations.hide()));
    ObjectNode required = model.putObject("required");
    new TreeMap<>(declarations.required()).forEach((path, byAddress) -> {
      ObjectNode entry = required.putObject(path);
      new TreeMap<>(byAddress).forEach(entry::put);
    });
    ObjectNode channels = model.putObject("channels");
    new TreeMap<>(declarations.channels()).forEach((address, channel) -> channels.set(address, channel(channel)));
    ObjectNode resources = model.putObject("resources");
    new TreeMap<>(declarations.resources()).forEach((path, resource) -> resources.set(path, resource(resource)));
    return model;
  }

  private static ObjectNode channel(Channels.Channel channel) {
    ObjectNode node = JSON.objectNode().put("receive", channel.receive()).put("send", channel.send());
    node.set("payload", channel.payload());
    return node;
  }

  private static ObjectNode resource(Resource resource) {
    ObjectNode node = JSON.objectNode().put("name", resource.name()).put("http", resource.http());
    node.set("operations", texts(resource.operations().stream().map(operation -> operation.name).toList()));
    node.set("schema", resource.schema());
    node.set("properties", texts(new TreeSet<>(resource.properties().keySet())));
    node.set("parameters", JSON.objectNode().setAll(new TreeMap<>(resource.parameters())));
    node.put("countsTotal", resource.countsTotal());
    node.putObject("versioning").put("answered", resource.versioning().answered())
        .put("expected", resource.versioning().expected());
    node.set("access", access(resource.access()));
    node.putObject("delegates").put("driving", resource.delegates().driving())
        .put("usecase", resource.delegates().usecase()).put("driven", resource.delegates().driven());
    node.put("table", resource.table());
    node.set("columns", JSON.objectNode().setAll(texts(resource.columns())));
    if (!resource.references().isEmpty()) node.set("references", JSON.objectNode().setAll(texts(resource.references())));
    if (!resource.totals().isEmpty()) node.set("totals", JSON.objectNode().setAll(texts(resource.totalDescriptions())));
    if (resource.own() != null) node.put("own", resource.own().description());
    if (!resource.seen().isEmpty()) {
      ObjectNode seen = node.putObject("seen");
      new TreeMap<>(resource.seen()).forEach((property, admitted) -> seen.put(property, admitted.description()));
    }
    if (!resource.numbers().isEmpty()) node.set("numbers", JSON.objectNode().setAll(texts(resource.numberDescriptions())));
    if (resource.groups() != null) node.set("groups", groups(resource.groups()));
    if (resource.history() != null) node.set("history", history(resource.history()));
    if (resource.files() != null) node.set("files", files(resource.files()));
    node.put("state", resource.state());
    node.set("actions", actions(resource.actions()));
    node.set("receive", JSON.objectNode().setAll(texts(resource.receive())));
    node.set("send", operations(resource.send()));
    node.set("hooks", JSON.objectNode().setAll(texts(resource.hookNames())));
    node.set("ruleBindings", ruleBindings(resource.ruleBindings()));
    return node;
  }

  /** What each rule binding reads, permits by and stores, as the decision archive records it. */
  private static ObjectNode ruleBindings(Map<String, RuleBinding> bindings) {
    ObjectNode node = JSON.objectNode();
    new TreeMap<>(bindings).forEach((name, binding) -> {
      ObjectNode entry = node.putObject(name).put("rule", binding.name());
      entry.set("inputs", JSON.objectNode().setAll(texts(binding.inputDescriptions())));
      entry.put("allow", binding.allow());
      entry.set("outputs", JSON.objectNode().setAll(texts(binding.outputPaths())));
      entry.put("usesStored", binding.usesStored());
      if (binding.refusal() != null) {
        ObjectNode refusal = entry.putObject("refusal");
        if (binding.refusal().property() != null) refusal.put("property", binding.refusal().property());
        refusal.put("message", binding.refusal().message());
      }
    });
    return node;
  }

  private static ObjectNode access(Map<Operation<?, ?>, Access> access) {
    ObjectNode node = JSON.objectNode();
    byName(access).forEach((name, one) -> node.set(name, access(one)));
    return node;
  }

  private static ObjectNode access(Access access) {
    ObjectNode node = JSON.objectNode().put("open", access.open());
    ArrayNode alternatives = node.putArray("alternatives");
    access.alternatives().forEach(roles -> alternatives.add(texts(new TreeSet<>(roles))));
    return node;
  }

  private static ObjectNode groups(Groups groups) {
    ObjectNode node = JSON.objectNode().put("of", groups.of());
    node.set("by", JSON.objectNode().setAll(texts(groups.keyDescriptions())));
    return node.set("totals", JSON.objectNode().setAll(texts(groups.totalDescriptions())));
  }

  private static ObjectNode history(History history) {
    ObjectNode node = JSON.objectNode().put("of", history.of());
    Map<String, String> properties = new TreeMap<>();
    history.properties().forEach((word, property) -> properties.put(word.word, property));
    node.set("properties", JSON.objectNode().setAll(texts(properties)));
    history.values().forEach(node.putArray("values")::add);
    return node;
  }

  private static ObjectNode files(ItemFiles files) {
    ObjectNode node = JSON.objectNode().put("of", files.of());
    Map<String, String> properties = new TreeMap<>();
    files.properties().forEach((word, property) -> properties.put(word.word, property));
    node.set("properties", JSON.objectNode().setAll(texts(properties)));
    return node.put("maxBytes", files.maxBytes());
  }

  private static ObjectNode actions(Map<String, Resource.Transition> actions) {
    ObjectNode node = JSON.objectNode();
    new TreeMap<>(actions).forEach((name, transition) -> {
      ObjectNode entry = node.putObject(name);
      entry.set("from", texts(transition.from()));
      entry.put("to", transition.to());
      entry.set("set", JSON.objectNode().setAll(texts(transition.set())));
      if (transition.due() != null) entry.put("due", transition.due().description());
      if (transition.together() != null) {
        ObjectNode together = entry.putObject("together");
        together.set("access", access(transition.together().access()));
        together.put("most", transition.together().most());
      }
      if (transition.input() == null) {
        entry.putNull("input");
      } else {
        entry.putObject("input").put("required", transition.input().required()).set("schema", transition.input().schema());
      }
    });
    return node;
  }

  private static ObjectNode operations(Map<Operation<?, ?>, String> channels) {
    ObjectNode node = JSON.objectNode();
    byName(channels).forEach(node::put);
    return node;
  }

  private static <V> Map<String, V> byName(Map<Operation<?, ?>, V> values) {
    Map<String, V> sorted = new TreeMap<>(Comparator.naturalOrder());
    values.forEach((operation, value) -> sorted.put(operation.name, value));
    return sorted;
  }

  private static ArrayNode texts(Collection<String> values) {
    ArrayNode list = JSON.arrayNode();
    values.stream().sorted().forEach(list::add);
    return list;
  }

  private static Map<String, JsonNode> texts(Map<String, String> values) {
    Map<String, JsonNode> sorted = new TreeMap<>();
    values.forEach((key, value) -> sorted.put(key, JSON.textNode(value)));
    return sorted;
  }

  private static String relative(Path home, Path file) {
    return file == null ? null : home.toAbsolutePath().normalize().relativize(file.toAbsolutePath().normalize()).toString();
  }
}
