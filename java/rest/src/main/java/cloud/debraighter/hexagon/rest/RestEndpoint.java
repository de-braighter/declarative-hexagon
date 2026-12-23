package cloud.debraighter.hexagon.rest;

import cloud.debraighter.hexagon.Call;
import cloud.debraighter.hexagon.Operation;
import cloud.debraighter.hexagon.Access;
import cloud.debraighter.hexagon.Page;
import cloud.debraighter.hexagon.Pages;
import cloud.debraighter.hexagon.Part;
import cloud.debraighter.hexagon.Person;
import cloud.debraighter.hexagon.Problem;
import cloud.debraighter.hexagon.Query;
import cloud.debraighter.hexagon.Resource;
import cloud.debraighter.hexagon.SignIn;
import cloud.debraighter.hexagon.Tags;
import cloud.debraighter.hexagon.Description;
import cloud.debraighter.hexagon.Weaver;
import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** Speaks HTTP for the woven resources, whatever server receives the requests. */
public final class RestEndpoint {
  /** @param body null if there is none */
  public record Answer(int status, String contentType, Map<String, String> headers, byte[] body) {}

  /**
   * @param method in capital letters
   * @param path the decoded path
   * @param query the query string as it was sent, or null
   * @param headers the first value of a header by its name in small letters
   */
  public record Request(String method, String path, String query, Map<String, String> headers, byte[] body) {
    String header(String name) {
      return headers.get(name.toLowerCase());
    }
  }

  /** More than an item of simple values ever needs. */
  public static final int MAX_BODY = 1 << 20;

  /** The page may load and reach nothing but its own application, and no other page may frame it. */
  private static final Map<String, String> FILE_HEADERS = Map.of(
      "Content-Security-Policy", "default-src 'none'; script-src 'self'; style-src 'self'; img-src 'self'; "
          + "connect-src 'self'; base-uri 'none'; form-action 'none'; frame-ancestors 'none'",
      "Cache-Control", "no-cache");

  private static final ObjectMapper JSON = new ObjectMapper()
      .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
      .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
      .enable(JsonGenerator.Feature.WRITE_BIGDECIMAL_AS_PLAIN);

  private final Map<String, Weaver.Woven> resources;
  private final Map<String, Pages.File> files;
  private final SignIn signIn;
  /** The path under which this application is reached as a part of another one. Empty if it is none. */
  private final String place;
  /** The applications this one is made of, by the path under which each of them is reached. */
  private final Map<String, RestEndpoint> parts = new HashMap<>();
  /** The calls the whole application does not offer to the outside, with their full paths. */
  private final Set<String> hidden;

  public RestEndpoint(Map<String, Weaver.Woven> resources) {
    this(new Weaver.Application(resources, Map.of()));
  }

  public RestEndpoint(Weaver.Application application) {
    this(application, "", application.hidden());
  }

  private RestEndpoint(Weaver.Application application, String place, Set<String> hidden) {
    this.place = place;
    this.hidden = hidden;
    application.parts().forEach((at, part) -> parts.put(at, new RestEndpoint(part, place + at, hidden)));
    this.resources = new HashMap<>(application.resources());
    this.files = application.files();
    this.signIn = application.signIn();
    // A resource that lives on messages only is not there for HTTP.
    this.resources.values().removeIf(woven -> woven.adapter() == null);
  }

  public Answer handle(Request request) throws IOException {
    Answer answer = answer(request);
    Map<String, String> headers = new HashMap<>(answer.headers());
    headers.put("X-Content-Type-Options", "nosniff");
    return new Answer(answer.status(), answer.contentType(), headers, answer.body());
  }

  private Answer answer(Request request) throws IOException {
    try {
      Origin.check(request, signIn);
      if (signIn != null && signIn.paths().contains(request.path())) return signIn(request);
      Answer file = file(request);
      if (file != null) return file;
      for (var part : parts.entrySet()) {
        String at = part.getKey();
        if (!request.path().equals(at) && !request.path().startsWith(at + "/")) continue;
        // A part sees the paths of its own contract and does not know where it was put.
        String inside = request.path().length() == at.length() ? "/" : request.path().substring(at.length());
        return part.getValue().answer(new Request(request.method(), inside, request.query(), request.headers(), request.body()));
      }
      return dispatch(request);
    } catch (Problem problem) {
      return problem(problem.status, problem.getMessage(), problem.errors, Map.of());
    } catch (RuntimeException e) {
      e.printStackTrace(); // the details are for the operator, not for the caller
      return problem(500, "Internal error", List.of(), Map.of());
    }
  }

  private static SignIn.Request asked(Request request) {
    return new SignIn.Request(request.method(), request.path(), request.query(), request.headers());
  }

  private Answer signIn(Request request) {
    SignIn.Answer answer = signIn.answer(asked(request));
    return new Answer(answer.status(), "text/html; charset=utf-8", answer.headers(),
        answer.html() == null ? null : answer.html().getBytes(StandardCharsets.UTF_8));
  }

  /** @param body as far as a server reads it, so one byte too many is enough */
  private static void checkBody(byte[] body, String type) {
    if (body.length == 0) return;
    if (body.length > MAX_BODY) throw new Problem(413, "The request body is too large");
    if (type == null || !type.split(";")[0].strip().equalsIgnoreCase("application/json")) {
      throw new Problem(415, "The contract takes application/json");
    }
  }

  /** The file at this path, or null. */
  private Answer file(Request request) throws IOException {
    Pages.File file = files.get(request.path());
    boolean start = file == null && files.containsKey(request.path() + "/");
    if (file == null && !start) return null;
    if (!request.method().equals("GET") && !request.method().equals("HEAD")) {
      return problem(405, "This is a page", List.of(), Map.of("Allow", "GET, HEAD"));
    }
    // Relative, because the application may not know the address it is reached at.
    if (start) return new Answer(308, null, Map.of("Location", last(request.path()) + "/"), null);
    if (file == Pages.PERSON) return whoAsks(request);
    return new Answer(200, file.contentType(), FILE_HEADERS, file.content());
  }

  /** Who asks, and what this person may do. A page offers only that. */
  private Answer whoAsks(Request request) throws IOException {
    Person person = signIn == null ? null : signIn.person(asked(request));
    ObjectNode answer = JSON.createObjectNode().put("name", person == null ? null : person.name())
        .put("signIn", signIn != null && signIn.paths().contains(SignIn.IN));
    ObjectNode may = answer.putObject("may");
    resources.forEach((path, woven) -> {
      ObjectNode here = may.putObject(path);
      var operations = here.putArray("operations");
      var actions = here.putArray("actions");
      woven.resource().operations().stream().filter(operation -> woven.resource().access(operation).allows(person))
          .forEach(operation -> (operation.action ? actions : operations).add(operation.segment()));
    });
    return new Answer(200, "application/json", Map.of("Cache-Control", "no-store"), JSON.writeValueAsBytes(answer));
  }

  /** Turns the HTTP request into a call, sends it through the hexagon and answers with the result. */
  private Answer dispatch(Request request) throws IOException {
    String path = request.path();
    byte[] body = request.body();
    String id = null;
    String action = null;
    Weaver.Woven woven = resources.get(path);
    if (woven == null) { // /things/{id}
      id = last(path);
      woven = id.isEmpty() ? null : resources.get(parent(path));
    }
    if (woven == null && !parent(parent(path)).isEmpty()) { // /things/{id}/action
      action = last(path);
      id = last(parent(path));
      woven = action.isEmpty() || id.isEmpty() ? null : resources.get(parent(parent(path)));
    }
    String segment = action;
    if (woven == null || segment != null
        && woven.resource().operations().stream().noneMatch(o -> o.action && o.segment().equals(segment))) {
      throw new Problem(404, "No resource at " + place + path);
    }

    String method = request.method().toLowerCase();
    boolean onItem = id != null;
    String resource = woven.resource().path();
    var available = woven.resource().operations().stream()
        .filter(o -> segment == null ? !o.action && o.onItem == onItem : o.action && o.segment().equals(segment))
        .toList();
    if (!hidden.isEmpty()) {
      var offered = available.stream().filter(o -> !hidden.contains(Description.call(place + resource, o))).toList();
      // A hidden call is not there for the outside, so it answers like a path nobody has.
      if (offered.isEmpty() && !available.isEmpty()) throw new Problem(404, "No resource at " + place + path);
      available = offered;
    }
    var operation = available.stream().filter(o -> o.method.equals(method)).findFirst();
    if (operation.isEmpty()) {
      return problem(405, "The contract does not offer " + request.method() + " " + place + path, List.of(),
          Map.of("Allow", available.stream().map(o -> o.method.toUpperCase()).collect(Collectors.joining(", "))));
    }
    Part adapter = woven.adapter();
    Operation<?, ?> chosen = operation.get();
    // First who, then what: nobody hears anything about an item or a body that is not theirs to change.
    Access access = woven.resource().access(chosen);
    Person person = signIn == null ? null : signIn.person(asked(request));
    if (!access.allows(person)) {
      return person == null
          ? problem(401, "Sign in first", List.of(), Map.of("WWW-Authenticate", "Session"))
          : problem(403, "This needs a role that " + person.name() + " does not have", List.of(), Map.of());
    }
    checkBody(body, request.header("Content-Type"));
    Tags expected = woven.resource().versioning().expected() ? Tags.read(request.header("If-Match")) : null;
    JsonNode answer = null;
    Map<String, String> headers = new HashMap<>();
    if (!access.open()) headers.put("Cache-Control", "no-store"); // the next person at this browser may be another one
    if (chosen == Operation.LIST) {
      Page page = handled(adapter, Call.of(Operation.LIST, new Query(query(request.query()))).person(person));
      if (woven.resource().countsTotal()) {
        headers.put("X-Total-Count", String.valueOf(page.total()));
      }
      answer = JSON.createArrayNode().addAll(page.items());
    } else if (chosen == Operation.CREATE) {
      answer = handled(adapter, Call.of(Operation.CREATE, object(body)).person(person));
    } else if (chosen == Operation.READ) {
      Call<String, ObjectNode> call = Call.of(Operation.READ, id).person(person);
      answer = handled(adapter, call);
      if (woven.resource().versioning().answered() && call.revision() != null) {
        headers.put("ETag", Tags.of(call.revision()));
      }
    } else if (chosen == Operation.UPDATE) {
      // The answer has no ETag: RFC 9110 does not allow one here, because the application may have changed the item.
      answer = handled(adapter, Call.of(Operation.UPDATE, object(body).put("id", id)).expected(expected).person(person));
    } else if (chosen == Operation.DELETE) {
      adapter.handle(Call.of(Operation.DELETE, id).expected(expected).person(person));
    } else {
      Call<String, ObjectNode> call = Call.of(Operation.action(segment), id).expected(expected).person(person);
      Resource.Input input = woven.resource().actions().get(segment).input();
      if (input != null && (input.required() || body.length > 0)) call.arguments(object(body));
      answer = handled(adapter, call);
    }
    return new Answer(chosen.status, "application/json", headers, answer == null ? null : JSON.writeValueAsBytes(answer));
  }

  private static <I, O> O handled(Part adapter, Call<I, O> call) {
    adapter.handle(call);
    return call.output();
  }

  private static ObjectNode query(String raw) {
    ObjectNode query = JSON.createObjectNode();
    if (raw == null) return query;
    for (String pair : raw.split("&")) {
      if (pair.isEmpty()) continue;
      String[] parts = pair.split("=", 2);
      String name = decode(parts[0]);
      if (query.has(name)) throw Problem.invalid("'" + name + "' is given more than once");
      query.put(name, parts.length == 2 ? decode(parts[1]) : "");
    }
    return query;
  }

  private static String last(String path) {
    return path.substring(path.lastIndexOf('/') + 1);
  }

  private static String parent(String path) {
    return path.substring(0, Math.max(0, path.lastIndexOf('/')));
  }

  private static String decode(String text) {
    return URLDecoder.decode(text, StandardCharsets.UTF_8);
  }

  private static ObjectNode object(byte[] body) throws IOException {
    try {
      if (JSON.readTree(body) instanceof ObjectNode object) return object;
      throw Problem.invalid("The request body must be a JSON object");
    } catch (JsonProcessingException e) {
      throw Problem.invalid("The request body is not valid JSON");
    }
  }

  private static Answer problem(int status, String detail, List<Problem.Error> errors, Map<String, String> headers)
      throws IOException {
    ObjectNode body = JSON.createObjectNode().put("status", status).put("detail", detail);
    if (!errors.isEmpty()) {
      var list = body.putArray("errors");
      errors.forEach(error -> list.addObject().put("property", error.property()).put("message", error.message()));
    }
    return new Answer(status, "application/problem+json", headers, JSON.writeValueAsBytes(body));
  }
}
