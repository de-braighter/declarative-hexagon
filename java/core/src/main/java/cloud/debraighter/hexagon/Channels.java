package cloud.debraighter.hexagon;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.dataformat.yaml.YAMLMapper;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Reads the channels out of a plain AsyncAPI 3 document. No extensions are needed or used. */
public final class Channels {
  private static final YAMLMapper YAML = new YAMLMapper();

  /**
   * @param receive whether the application receives messages on this channel
   * @param send whether the application sends messages on this channel
   * @param payload the schema of the message
   */
  public record Channel(boolean receive, boolean send, JsonNode payload) {}

  /** A place in a file, so that a reference found there can be followed. */
  private record Place(Path file, JsonNode node) {
    /** Follows references, also into other files: a channel or an item is described only once. */
    Place resolved() {
      Place place = this;
      while (place.node.has("$ref")) {
        String[] reference = place.node.path("$ref").asText().split("#", 2);
        Path target = reference[0].isEmpty() ? place.file : place.file.resolveSibling(reference[0]);
        place = new Place(target, load(target).at(reference.length == 2 ? reference[1] : ""));
      }
      return place;
    }
  }

  private Channels() {}

  /** Returns the channels by address. */
  static Map<String, Channel> read(Path file, List<String> problems) {
    Map<String, Channel> channels = new TreeMap<>();
    load(file).path("operations").properties().forEach(operation -> {
      Place channel = new Place(file, operation.getValue().path("channel")).resolved();
      String address = channel.node().path("address").asText();
      String action = operation.getValue().path("action").asText();
      if (address.isEmpty() || !List.of("send", "receive").contains(action)) {
        problems.add("asyncapi operation " + operation.getKey() + ": needs action send or receive and a channel with an address");
        return;
      }
      JsonNode message = channel.node().path("messages").elements().hasNext()
          ? channel.node().path("messages").elements().next() : channel.node().path("messages");
      // The payload is checked on its own, so everything it refers to is put in its place.
      JsonNode payload = References.inline(channel.file(), message.path("payload"), false, Channels::load, problems);
      Channel known = channels.getOrDefault(address, new Channel(false, false, payload));
      channels.put(address, new Channel(
          known.receive() || action.equals("receive"), known.send() || action.equals("send"), payload));
    });
    return channels;
  }

  private static JsonNode load(Path file) {
    try {
      YamlVersions.check(file);
      return YAML.readTree(file.toFile());
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }
}
