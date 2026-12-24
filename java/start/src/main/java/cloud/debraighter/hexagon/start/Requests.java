package cloud.debraighter.hexagon.start;

import cloud.debraighter.hexagon.Operation;
import cloud.debraighter.hexagon.Resource;
import cloud.debraighter.hexagon.SearchParameters;
import cloud.debraighter.hexagon.SignIn;
import cloud.debraighter.hexagon.Weaver;
import cloud.debraighter.hexagon.rest.RestEndpoint;
import cloud.debraighter.hexagon.rest.RestEndpoint.Answer;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** Does the steps by requests to the service, without a port. */
final class Requests implements Scenarios.Way {
  /** Only a visit sends it. No port is open, so nobody else can. */
  private static final String PERSON = "x-scenario-person";

  @Override
  public SignIn signIn(InventedPersons persons) {
    return request -> persons.person(request.headers().get(PERSON));
  }

  @Override
  public String run(Weaver.Application application, List<Scenarios.Step> steps) throws IOException {
    return new Visit(application).run(steps);
  }

  /** One scenario. */
  private static final class Visit {
    /** What a person has seen of an item. @param tag its version, or null */
    private record Seen(ObjectNode item, String tag) {}

    private static final ObjectMapper JSON = JsonMapper.builder().enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS).build();
    /** The tag of a person who has never seen the item. It fits no version. */
    private static final String NEVER_SEEN = "\"never-seen\"";

    private static final int INVALID = 400;
    private static final int GONE = 404;

    private final Weaver.Application application;
    private final RestEndpoint endpoint;
    private final Map<String, String> ids = new HashMap<>();
    private final Map<String, String> names = new HashMap<>();
    /** By person and item: everybody acts on what they have seen themselves. */
    private final Map<List<String>, Seen> seen = new HashMap<>();

    Visit(Weaver.Application application) {
      this.application = application;
      this.endpoint = new RestEndpoint(application);
    }

    /** Returns what went wrong first, or null. */
    String run(List<Scenarios.Step> steps) throws IOException {
      for (Scenarios.Step step : steps) {
        String failure = run(step);
        if (failure != null) return step + ": " + failure;
      }
      return null;
    }

    private String run(Scenarios.Step step) throws IOException {
      Resource resource = application.resources().get(step.at()).resource();
      boolean changes = step.item() != null && step.operation() != Operation.READ;
      List<String> who = Arrays.asList(step.as(), step.item());
      Answer looked = changes && !seen.containsKey(who) ? look(resource, step.as(), step.item()) : null;
      Seen before = changes ? seen.get(who) : null;

      String path = step.at() + (step.item() == null ? "" : "/" + ids.get(step.item()))
          + (step.operation().action ? "/" + step.operation().segment() : "");
      Map<String, String> headers = new HashMap<>();
      if (changes && resource.versioning().expected()) {
        headers.put("if-match", before == null || before.tag() == null ? NEVER_SEEN : before.tag());
      }
      Answer answer = send(step.as(), step.operation(), path, query(step), headers, body(resource, step, before));
      // Who has never seen an item that is gone has no form to fill, so an empty one is not what is wrong.
      if (answer.status() == INVALID && looked != null && looked.status() == GONE) answer = looked;
      JsonNode body = answer.body() == null || answer.body().length == 0 ? null : JSON.readTree(answer.body());
      String failure = step.refused() == 0 ? accepted(resource, step, answer, body) : refused(step, answer, body);
      if (failure != null || step.refused() != 0) return failure;

      if (step.name() != null) {
        ids.put(step.name(), body.path("id").asText());
        names.put(body.path("id").asText(), step.name());
        look(resource, step.as(), step.name());
      } else if (step.operation() == Operation.READ) {
        seen.put(who, new Seen((ObjectNode) body, answer.headers().get("ETag")));
      } else if (changes) {
        look(resource, step.as(), step.item());
      }
      return null;
    }

    /**
     * What a person sees of an item now. Whoever has seen it before remembers that.
     *
     * @return the answer, or null if the contract has no way to see one
     */
    private Answer look(Resource resource, String as, String item) throws IOException {
      List<String> who = Arrays.asList(as, item);
      if (!resource.operations().contains(Operation.READ)) return null;
      Answer answer = send(as, Operation.READ, resource.path() + "/" + ids.get(item), null, Map.of(), null);
      if (answer.status() == Operation.READ.status) {
        seen.put(who, new Seen((ObjectNode) JSON.readTree(answer.body()), answer.headers().get("ETag")));
      }
      return answer;
    }

    private Answer send(String as, Operation<?, ?> operation, String path, String query, Map<String, String> more, ObjectNode body)
        throws IOException {
      Map<String, String> headers = new HashMap<>(more);
      if (as != null) headers.put(PERSON, as);
      if (body != null) headers.put("content-type", "application/json");
      return endpoint.handle(new RestEndpoint.Request(operation.method.toUpperCase(), path, query, headers,
          body == null ? new byte[0] : JSON.writeValueAsBytes(body)));
    }

    private String query(Scenarios.Step step) {
      if (step.operation() != Operation.LIST || step.with().isEmpty()) return null;
      return step.with().properties().stream().map(input -> encode(input.getKey()) + "=" + encode(value(input.getValue()).asText()))
          .collect(Collectors.joining("&"));
    }

    private static String encode(String text) {
      return URLEncoder.encode(text, StandardCharsets.UTF_8);
    }

    /** An update sends the whole item, so what the step does not name stays as this person has seen it. */
    private ObjectNode body(Resource resource, Scenarios.Step step, Seen before) {
      Operation<?, ?> operation = step.operation();
      if (operation == Operation.LIST || operation == Operation.READ || operation == Operation.DELETE) return null;
      if (operation.action) {
        // Whoever leaves a form empty still sends it.
        Resource.Input input = resource.actions().get(operation.segment()).input();
        if (input == null || !input.required() && step.with().isEmpty()) return null;
      }
      ObjectNode body = JSON.createObjectNode();
      if (operation == Operation.UPDATE && before != null) {
        before.item().properties().stream().filter(property -> !resource.readOnly(property.getKey()))
            .forEach(property -> body.set(property.getKey(), property.getValue()));
      }
      step.with().properties().forEach(input -> {
        if (input.getValue().isNull()) body.remove(input.getKey());
        else body.set(input.getKey(), value(input.getValue()));
      });
      return body;
    }

    /** The id for the name of an item, and everything else as it is. */
    private JsonNode value(JsonNode said) {
      return said.isObject() ? JSON.getNodeFactory().textNode(ids.get(said.get("item").asText())) : said;
    }

    private String accepted(Resource resource, Scenarios.Step step, Answer answer, JsonNode body) throws IOException {
      if (answer.status() != step.operation().status) return "refused with " + answer.status() + ", " + body.path("detail").asText();
      if (step.then() == null) return null;
      if (step.then().isArray()) return list(step, items(resource, step, body));
      List<String> differences = new ArrayList<>();
      step.then().properties().forEach(expected -> {
        JsonNode found = body.get(expected.getKey());
        if (!same(value(expected.getValue()), found)) {
          differences.add(expected.getKey() + " must be " + value(expected.getValue()) + ", and is " + (found == null ? "null" : found));
        }
      });
      return differences.isEmpty() ? null : String.join("; ", differences);
    }

    /** A list may come in pages. All of them belong to it, unless the step asks for one. */
    private List<JsonNode> items(Resource resource, Scenarios.Step step, JsonNode first) throws IOException {
      List<JsonNode> items = new ArrayList<>();
      first.forEach(items::add);
      if (!resource.parameters().containsKey(SearchParameters.OFFSET) || step.with().has(SearchParameters.OFFSET)
          || step.with().has(SearchParameters.LIMIT)) return items;
      Set<JsonNode> known = new HashSet<>(items);
      for (JsonNode page = first; !page.isEmpty(); ) {
        String search = query(step);
        String query = (search == null ? "" : search + "&") + SearchParameters.OFFSET + "=" + items.size();
        Answer answer = send(step.as(), Operation.LIST, step.at(), query, Map.of(), null);
        if (answer.status() != Operation.LIST.status) break; // the contract limits how far one may go
        page = JSON.readTree(answer.body());
        for (JsonNode item : page) {
          if (!known.add(item)) return items; // whoever keeps the items does not know pages
          items.add(item);
        }
      }
      return items;
    }

    private String list(Scenarios.Step step, List<JsonNode> items) {
      List<String> expected = new ArrayList<>();
      step.then().forEach(name -> expected.add(name.asText()));
      List<String> found = new ArrayList<>();
      items.forEach(item -> found.add(names.getOrDefault(item.path("id").asText(), "an item without a name")));
      if (!step.with().has("sort")) {
        expected.sort(null);
        found.sort(null);
      }
      return expected.equals(found) ? null : "must list " + expected + ", and lists " + found;
    }

    private static boolean same(JsonNode expected, JsonNode found) {
      if (expected.isNull() || found == null || found.isNull()) return expected.isNull() && (found == null || found.isNull());
      if (expected.isNumber() && found.isNumber()) return expected.decimalValue().compareTo(found.decimalValue()) == 0;
      return expected.equals(found);
    }

    private static String refused(Scenarios.Step step, Answer answer, JsonNode body) {
      if (answer.status() < 400) return "must be refused with " + step.refused() + ", and was done";
      if (answer.status() != step.refused()) {
        return "must be refused with " + step.refused() + ", and was with " + answer.status() + ", " + body.path("detail").asText();
      }
      if (step.property() == null) return null;
      for (JsonNode error : body.path("errors")) if (error.path("property").asText().equals(step.property())) return null;
      return "the refusal must be about " + step.property() + ", and is: " + body.path("detail").asText();
    }
  }
}
