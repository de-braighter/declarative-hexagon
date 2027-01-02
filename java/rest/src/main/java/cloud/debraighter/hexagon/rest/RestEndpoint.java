package cloud.debraighter.hexagon.rest;

import cloud.debraighter.hexagon.Access;
import cloud.debraighter.hexagon.Call;
import cloud.debraighter.hexagon.Description;
import cloud.debraighter.hexagon.DocumentForm;
import cloud.debraighter.hexagon.Door;
import cloud.debraighter.hexagon.Failures;
import cloud.debraighter.hexagon.LongTexts;
import cloud.debraighter.hexagon.Operation;
import cloud.debraighter.hexagon.Page;
import cloud.debraighter.hexagon.Pages;
import cloud.debraighter.hexagon.Part;
import cloud.debraighter.hexagon.Person;
import cloud.debraighter.hexagon.Problem;
import cloud.debraighter.hexagon.Query;
import cloud.debraighter.hexagon.Resource;
import cloud.debraighter.hexagon.SignIn;
import cloud.debraighter.hexagon.Tags;
import cloud.debraighter.hexagon.Together;
import cloud.debraighter.hexagon.Weaver;
import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;
import java.util.stream.Stream;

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

  /** How many bytes a request may hold unless the environment says otherwise: more than an item of simple values needs. */
  public static final int DEFAULT_MAX_REQUEST_BYTES = 1 << 20;

  /** The page may load and reach nothing but its own application, and no other page may frame it. */
  private static final Map<String, String> FILE_HEADERS = Map.of(
      "Content-Security-Policy", "default-src 'none'; script-src 'self'; style-src 'self'; img-src 'self'; font-src 'self'; "
          + "connect-src 'self'; base-uri 'none'; form-action 'none'; frame-ancestors 'none'",
      "Cache-Control", "no-cache");

  private static final ObjectMapper JSON = new ObjectMapper(LongTexts.factory())
      .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
      .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
      .enable(JsonGenerator.Feature.WRITE_BIGDECIMAL_AS_PLAIN);

  private final Map<String, Weaver.Woven> resources;
  private final Map<String, Pages.File> files;
  private final SignIn signIn;
  private final int maxRequestBytes;
  /** The path under which this application is reached as a part of another one. Empty if it is none. */
  private final String place;
  /** The applications this one is made of, by the path under which each of them is reached. */
  private final Map<String, RestEndpoint> parts = new HashMap<>();
  /** The calls the whole application does not offer to the outside, with their full paths. */
  private final Set<String> hidden;
  /** The other ways into the application, by path. Only the whole application has some. */
  private final Map<String, Door> doors = new HashMap<>();
  private final Calls calls;

  public RestEndpoint(Map<String, Weaver.Woven> resources) {
    this(new Weaver.Application(resources, Map.of()));
  }

  public RestEndpoint(Weaver.Application application) {
    this(application, DEFAULT_MAX_REQUEST_BYTES);
  }

  /** @param maxRequestBytes how many bytes a request may hold */
  public RestEndpoint(Weaver.Application application, int maxRequestBytes) {
    this(application, "", application.hidden(), application.signIn(), maxRequestBytes);
  }

  /** @param signIn who knows the persons of the whole application. Its parts hear from it who asks */
  private RestEndpoint(Weaver.Application application, String place, Set<String> hidden, SignIn signIn, int maxRequestBytes) {
    this.maxRequestBytes = maxRequestBytes;
    this.place = place;
    this.hidden = hidden;
    application.parts().forEach((at, part) -> parts.put(at, new RestEndpoint(part, place + at, hidden, signIn, maxRequestBytes)));
    this.resources = new HashMap<>(application.resources());
    this.files = application.files();
    this.signIn = signIn;
    // A resource that lives on messages only is not there for HTTP.
    this.resources.values().removeIf(woven -> woven.adapter() == null);
    application.doors().forEach(door -> door.paths().forEach(path -> doors.put(path, door)));
    calls = doors.isEmpty() ? null : new Calls();
  }

  public Answer handle(Request request) throws IOException {
    Answer answer = answer(request);
    Map<String, String> headers = new HashMap<>(answer.headers());
    headers.put("X-Content-Type-Options", "nosniff");
    return new Answer(answer.status(), answer.contentType(), headers, answer.body());
  }

  private Answer answer(Request request) throws IOException {
    try {
      Door door = doors.get(request.path());
      if (door != null) return through(door, request);
      Origin.check(request, signIn);
      if (signIn != null && signIn.paths().contains(request.path())) return signIn(request);
      Answer file = file(request);
      return file != null ? file : inside(request);
    } catch (Problem problem) {
      return problem(problem.status, problem.getMessage(), problem.errors,
          problem.status == 401 ? Map.of("WWW-Authenticate", asked(request).bringsToken() ? "Bearer" : "Session") : Map.of());
    } catch (RuntimeException e) {
      Failures.report(e); // the details are for the operator, not for the caller
      return problem(500, "Internal error", List.of(), Map.of());
    }
  }

  /** The answer of the part at whose place the path lies, or else of the resources here. */
  private Answer inside(Request request) throws IOException {
    for (var part : parts.entrySet()) {
      String at = part.getKey();
      if (!request.path().equals(at) && !request.path().startsWith(at + "/")) continue;
      // A part sees the paths of its own contract and does not know where it was put.
      String inside = request.path().length() == at.length() ? "/" : request.path().substring(at.length());
      return part.getValue().inside(new Request(request.method(), inside, request.query(), request.headers(), request.body()));
    }
    return dispatch(request);
  }

  private Answer through(Door door, Request request) throws IOException {
    Origin.checkProgram(request, signIn);
    checkBody(request.body(), request.header("Content-Type"), maxRequestBytes);
    Door.Answer answer = door.answer(new Door.Request(asked(request), request.body()), calls);
    return new Answer(answer.status(), answer.contentType(), answer.headers(), answer.body());
  }

  /** What a door can do with the application. Every call takes the same way as one over HTTP. */
  private final class Calls implements Door.Calls {
    private final List<Door.Offer> offers = new ArrayList<>();
    private final Map<Door.Offer, Weaver.Woven> woven = new IdentityHashMap<>();

    Calls() {
      collect(RestEndpoint.this);
    }

    private void collect(RestEndpoint endpoint) {
      new TreeMap<>(endpoint.resources).forEach((path, found) -> found.resource().operations().stream()
          .filter(operation -> !endpoint.isHidden(found, operation)).forEach(operation -> {
            Door.Offer offer = new Door.Offer(endpoint.place + path, found.resource(), operation);
            offers.add(offer);
            woven.put(offer, found);
          }));
      new TreeMap<>(endpoint.parts).values().forEach(this::collect);
    }

    @Override
    public List<Door.Offer> offers() {
      return List.copyOf(offers);
    }

    @Override
    public Person person(SignIn.Request request) {
      return signIn == null ? null : signIn.agent(request);
    }

    @Override
    public String issuer() {
      return signIn == null ? null : signIn.issuer();
    }

    @Override
    public URI address() {
      return signIn == null ? null : signIn.address();
    }

    @Override
    public Door.Outcome call(Door.Offer offer, String id, ObjectNode input, String version, Person person) {
      Weaver.Woven found = woven.get(offer);
      if (found == null) throw new IllegalArgumentException("This application does not offer it");
      allow(found, offer.operation(), person); // before anything is said about the call itself
      if (offer.operation().onItem && (id == null || id.isEmpty())) throw Problem.invalid("id", "is required");
      return invoke(found, offer.operation(), id, new Input() {
        @Override
        public boolean given() {
          return input != null;
        }

        @Override
        public ObjectNode read() {
          return input == null ? JSON.createObjectNode() : input.deepCopy();
        }

        @Override
        public Tags expected() {
          return version == null ? null : Tags.only(version);
        }
      }, person);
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

  /**
   * How many bytes a server has to read of the body of a call, which is more for a new file than for any other. The
   * endpoint refuses what is longer, so one byte more is enough.
   *
   * @param path the decoded path
   */
  public int maxRequestBytes(String method, String path) {
    for (var part : parts.entrySet()) {
      if (path.startsWith(part.getKey() + "/")) return part.getValue().maxRequestBytes(method, path.substring(part.getKey().length()));
    }
    Weaver.Woven woven = resources.get(path);
    return woven == null || !method.equals("POST") ? maxRequestBytes : maxRequestBytes(woven.resource(), Operation.CREATE);
  }

  private int maxRequestBytes(Resource resource, Operation<?, ?> operation) {
    return resource.files() == null || operation != Operation.CREATE ? maxRequestBytes : maxRequestBytes + resource.files().maxWrittenBytes();
  }

  /** @param body as far as a server reads it, so one byte too many is enough */
  private static void checkBody(byte[] body, String type, int maxRequestBytes) {
    if (body.length == 0) return;
    if (body.length > maxRequestBytes) throw new Problem(413, "The request body is too large");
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
    // In the order of the paths, so every build writes the same text; the map of the resources has no order.
    Map<String, ObjectNode> may = new TreeMap<>();
    may(person, may);
    may.forEach(answer.putObject("may")::set);
    return new Answer(200, "application/json", Map.of("Cache-Control", "no-store"), JSON.writeValueAsBytes(answer));
  }

  /** What the person may do here and in the parts, by the path under which the outside reaches each resource. */
  private void may(Person person, Map<String, ObjectNode> may) {
    resources.forEach((path, woven) -> {
      ObjectNode here = JSON.createObjectNode();
      var operations = here.putArray("operations");
      var actions = here.putArray("actions");
      // A hidden call is not there for the outside, so the page does not offer it either.
      woven.resource().operations().stream().filter(operation -> !isHidden(woven, operation))
          .filter(operation -> woven.resource().access(operation).allows(person))
          .forEach(operation -> (operation.action ? actions : operations).add(operation.segment()));
      var together = woven.resource().togethers().stream().filter(one -> one.access().allows(person))
          .filter(one -> !isHidden(woven, one.operation())).toList();
      if (!together.isEmpty()) {
        var names = here.putArray("together");
        together.forEach(one -> names.add(one.operation().segment()));
      }
      Set<String> unseen = woven.resource().unseen(person);
      if (!unseen.isEmpty()) unseen.forEach(here.putArray("unseen")::add);
      may.put(place + path, here);
    });
    parts.values().forEach(part -> part.may(person, may));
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
    Together together = segment == null && id != null ? together(woven, id) : null;
    boolean onItem = id != null;
    var available = woven.resource().operations().stream()
        .filter(o -> segment == null ? !o.action && o.onItem == onItem : o.action && o.segment().equals(segment))
        .toList();
    if (!hidden.isEmpty()) {
      Weaver.Woven found = woven;
      var offered = available.stream().filter(o -> !isHidden(found, o)).toList();
      // A hidden call is not there for the outside, so it answers like a path nobody has.
      if (offered.isEmpty() && !available.isEmpty() && together == null) throw new Problem(404, "No resource at " + place + path);
      available = offered;
    }
    var operation = available.stream().filter(o -> o.method.equals(method)).findFirst();
    if (operation.isEmpty() && together != null && method.equals("post")) return together(woven, together, request);
    if (operation.isEmpty()) {
      return problem(405, "The contract does not offer " + request.method() + " " + place + path, List.of(),
          Map.of("Allow", Stream.concat(available.stream(), Stream.ofNullable(together).map(Together::operation))
              .map(o -> o.method.toUpperCase()).collect(Collectors.joining(", "))));
    }
    Operation<?, ?> chosen = operation.get();
    // First who, then what: nobody hears anything about an item or a body that is not theirs to change.
    Person person = signIn == null ? null : signIn.person(asked(request));
    allow(woven, chosen, person);
    checkBody(body, request.header("Content-Type"), maxRequestBytes(woven.resource(), chosen));
    Door.Outcome outcome = invoke(woven, chosen, id, new Input() {
      @Override
      public boolean given() {
        return body.length > 0;
      }

      @Override
      public ObjectNode read() {
        return chosen == Operation.LIST ? query(request.query()) : object(body);
      }

      @Override
      public Tags expected() {
        return Tags.read(request.header("If-Match"));
      }
    }, person);
    Map<String, String> headers = new HashMap<>();
    // The next person at this browser may be another one.
    if (!woven.resource().access(chosen).open()) headers.put("Cache-Control", "no-store");
    if (outcome.total() != null) headers.put("X-Total-Count", String.valueOf(outcome.total()));
    if (outcome.version() != null) headers.put("ETag", Tags.of(outcome.version()));
    if (chosen == Operation.READ && !woven.documents().isEmpty()) {
      headers.put("Vary", "Accept");
      var forms = woven.documents().stream().filter(one -> one.fits().test(outcome.item())).toList();
      DocumentForm form = Accepted.of(request.header("Accept"), forms);
      if (form != null) return document(chosen, form.written().apply(outcome.item()), headers);
    }
    JsonNode answer = outcome.items() != null ? outcome.items() : outcome.item();
    return new Answer(chosen.status, "application/json", headers, answer == null ? null : JSON.writeValueAsBytes(answer));
  }

  /** The action with several items that the path could also name, if the outside may know of it. An item whose id reads like it stays reachable. */
  private Together together(Weaver.Woven woven, String segment) {
    return woven.resource().togethers().stream().filter(one -> one.operation().segment().equals(segment))
        .filter(one -> !isHidden(woven, one.operation())).findFirst().orElse(null);
  }

  /** Does an action with all items that the body names, or with none of them if one refuses. */
  private Answer together(Weaver.Woven woven, Together together, Request request) throws IOException {
    Person person = signIn == null ? null : signIn.person(asked(request));
    allow(together.access(), person);
    checkBody(request.body(), request.header("Content-Type"), maxRequestBytes);
    List<Call<String, ObjectNode>> calls = ((RestDelegate) woven.adapter()).calls(together, object(request.body()), person);
    ArrayNode items = woven.store().together(() -> {
      ArrayNode done = JSON.createArrayNode();
      calls.forEach(call -> done.add(woven.resource().shown(doneOrRefused(woven.adapter(), call), person)));
      return done;
    });
    Map<String, String> headers = together.access().open() ? Map.of() : Map.of("Cache-Control", "no-store");
    return new Answer(together.operation().status, "application/json", headers, JSON.writeValueAsBytes(items));
  }

  /** The item after the action, or the refusal, which also says at which item it came. */
  private static ObjectNode doneOrRefused(Part adapter, Call<String, ObjectNode> call) {
    String id = call.input();
    try {
      return handled(adapter, call);
    } catch (Problem refused) {
      throw new Problem(refused.status, "Item " + id + ": " + refused.getMessage(), refused.errors);
    }
  }

  /** An item in another form than JSON. The ETag names the item as JSON, so another form of it goes without one. */
  private static Answer document(Operation<?, ?> read, DocumentForm.Written written, Map<String, String> headers) {
    headers.remove("ETag");
    headers.putAll(written.headers());
    return new Answer(read.status, written.contentType(), headers, written.content());
  }

  private boolean isHidden(Weaver.Woven woven, Operation<?, ?> operation) {
    return hidden.contains(Description.call(place + woven.resource().path(), operation));
  }

  /** What a caller sends with a call. It is read only once it is clear that this person may do it. */
  private interface Input {
    boolean given();

    ObjectNode read();

    /** The versions of the item that the caller has seen, or null. */
    Tags expected();
  }

  private static void allow(Weaver.Woven woven, Operation<?, ?> operation, Person person) {
    allow(woven.resource().access(operation), person);
  }

  private static void allow(Access access, Person person) {
    if (access.allows(person)) return;
    if (person == null) throw new Problem(401, "Sign in first");
    throw new Problem(403, "This needs a role that " + person.name() + " does not have");
  }

  /** Sends a call through the hexagon. Whoever comes in, by HTTP or by another door, comes by here. */
  private static Door.Outcome invoke(Weaver.Woven woven, Operation<?, ?> chosen, String id, Input input, Person person) {
    allow(woven, chosen, person);
    Part adapter = woven.adapter();
    Resource resource = woven.resource();
    Set<String> unseen = resource.unseen(person);
    Tags expected = resource.versioning().expected() ? input.expected() : null;
    if (chosen == Operation.LIST) {
      Page page = handled(adapter, Call.of(Operation.LIST, new Query(resource.checkAsked(input.read(), person))).person(person).unseen(unseen));
      ArrayNode items = JSON.createArrayNode();
      page.items().forEach(item -> items.add(resource.shown(item, person)));
      return new Door.Outcome(null, items, resource.countsTotal() ? page.total() : null, null);
    }
    if (chosen == Operation.READ) {
      Call<String, ObjectNode> call = Call.of(Operation.READ, id).person(person);
      ObjectNode item = handled(adapter, call);
      return new Door.Outcome(resource.shown(item, person), null, null, resource.versioning().answered() ? call.revision() : null);
    }
    ObjectNode item = null;
    if (chosen == Operation.CREATE) {
      item = handled(adapter, Call.of(Operation.CREATE, resource.checkWritten(input.read(), person)).person(person));
    } else if (chosen == Operation.UPDATE) {
      // The answer has no ETag: RFC 9110 does not allow one here, because the application may have changed the item.
      item = handled(adapter, Call.of(Operation.UPDATE, resource.checkWritten(input.read(), person).put("id", id)).expected(expected).person(person).unseen(unseen));
    } else if (chosen == Operation.DELETE) {
      adapter.handle(Call.of(Operation.DELETE, id).expected(expected).person(person));
    } else {
      Call<String, ObjectNode> call = Call.of(Operation.action(chosen.segment()), id).expected(expected).person(person);
      Resource.Input asked = resource.actions().get(chosen.segment()).input();
      if (asked != null && (asked.required() || input.given())) call.arguments(input.read());
      item = handled(adapter, call);
    }
    return new Door.Outcome(resource.shown(item, person), null, null, null);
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

  /**
   * The body as a JSON object. Bytes that are no UTF-8 are refused before Jackson reads them, since Jackson takes
   * some of them, such as the overlong C0 AF for a slash, and makes others into lone surrogates. A number whose
   * exponent no int holds is refused as Jackson refuses one of too many digits.
   */
  private static ObjectNode object(byte[] body) {
    try {
      StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(body));
      if (JSON.readTree(body) instanceof ObjectNode object) return object;
      throw Problem.invalid("The request body must be a JSON object");
    } catch (CharacterCodingException | JsonProcessingException | NumberFormatException e) {
      throw Problem.invalid("The request body is not valid JSON");
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  private static Answer problem(int status, String detail, List<Problem.Error> errors, Map<String, String> headers)
      throws IOException {
    ObjectNode body = JSON.createObjectNode().put("status", status).put("detail", detail);
    if (!errors.isEmpty()) {
      var list = body.putArray("errors");
      errors.forEach(error -> {
        ObjectNode one = list.addObject().put("property", error.property()).put("message", error.message());
        if (error.at() != null) one.put("at", error.at());
      });
    }
    return new Answer(status, "application/problem+json", headers, JSON.writeValueAsBytes(body));
  }
}
