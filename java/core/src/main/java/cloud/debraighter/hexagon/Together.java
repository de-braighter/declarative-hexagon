package cloud.debraighter.hexagon;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.StreamSupport;

/**
 * How an action is done with several items in one call, such as POST /bills/send: with all of them, or with none.
 *
 * @param operation the call beside the items, which a contract writes without an id
 * @param input the body: the ids of the items, and what the action takes
 * @param most how many items one call may name
 */
public record Together(Operation<?, ?> operation, Access access, Resource.Input input, int most) {
  /** The property of the body that names the items. */
  public static final String IDS = "ids";

  /** More items in one transaction would keep the others waiting for too long. */
  private static final int MOST_ITEMS = 1000;

  /** The path of one segment below a collection, such as /bills/send. */
  private static final Pattern BESIDE_ITEMS = Pattern.compile("(/[^{}]+)/([a-z][A-Za-z0-9]*)");

  /** A store that keeps several changes together. */
  public interface Store {
    /** Stores every change that the work makes, or none of them if it fails. */
    <T> T together(Supplier<T> work);
  }

  /**
   * Where a contract offers an action with several items.
   *
   * @param ofOne the same action with one item, as the contract describes it
   */
  record Place(String collection, String action, JsonNode ofOne) {}

  /** The place, if the contract has the same action on one item as well, or null. Any other path is a collection of its own. */
  static Place place(JsonNode document, String path) {
    Matcher beside = BESIDE_ITEMS.matcher(path);
    if (!beside.matches()) return null;
    Pattern onItem = Pattern.compile(Pattern.quote(beside.group(1)) + "/\\{[^/{}]+}/" + beside.group(2));
    return document.path("paths").properties().stream().filter(other -> onItem.matcher(other.getKey()).matches()).findFirst()
        .filter(other -> other.getValue().has("post"))
        .map(other -> new Place(beside.group(1), beside.group(2), other.getValue().path("post"))).orElse(null);
  }

  /** How many items the body may name, or 0 if it does not name them as it has to. */
  static int most(Resource.Input input) {
    JsonNode ids = input.properties().containsKey(IDS) ? input.properties().get(IDS) : input.schema().missingNode();
    boolean named = StreamSupport.stream(input.schema().path("required").spliterator(), false).anyMatch(name -> name.asText().equals(IDS));
    int least = ids.path("minItems").asInt();
    int most = ids.path("maxItems").asInt();
    boolean right = input.required() && named && ids.path("type").asText().equals("array")
        && ids.path("items").path("type").asText().equals("string") && ids.path("uniqueItems").asBoolean()
        && least >= 1 && most >= least && most <= MOST_ITEMS;
    return right ? most : 0;
  }

  static String wrongIds(String where) {
    return where + ": the request body has to be required, and has to name the items in a required property '" + IDS
        + "': { type: array, items: { type: string }, minItems: 1, maxItems: " + MOST_ITEMS + " or less, uniqueItems: true }";
  }

  /** Each item gets what the action takes, so the two bodies name the same. Null if they do. */
  static String problem(String where, Place place, Resource.Input input, Set<String> ofOne) {
    Set<String> ofAll = new java.util.HashSet<>(input.properties().keySet());
    ofAll.remove(IDS);
    return ofAll.equals(ofOne) ? null
        : where + ": beside '" + IDS + "' the request body has to take the same as POST " + place.collection() + "/{id}/" + place.action();
  }

  /** The ids that a checked body names, in its order. */
  public static List<String> ids(ObjectNode body) {
    return StreamSupport.stream(body.path(IDS).spliterator(), false).map(JsonNode::asText).toList();
  }
}
