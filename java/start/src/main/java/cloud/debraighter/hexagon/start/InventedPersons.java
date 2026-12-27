package cloud.debraighter.hexagon.start;

import cloud.debraighter.hexagon.Person;
import cloud.debraighter.hexagon.Problem;
import cloud.debraighter.hexagon.SignIn;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.StreamReadFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLMapper;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Persons to try an application with, before there is a real sign-in. Nobody proves anything: whoever
 * knows the key that is printed at the start chooses who to be. So it is for trying only, and what
 * obviously comes from another machine is refused.
 */
public final class InventedPersons implements SignIn {
  private static final int KEY_BYTES = 16;
  private static final int NAME_BYTES = 4;
  /** What a proxy adds. Behind one, the address of this machine no longer keeps strangers out. */
  private static final Set<String> PROXY = Set.of("forwarded", "via", "x-real-ip");

  private static final ObjectMapper STRICT_YAML =
      YAMLMapper.builder().enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION).build();

  private final Map<String, Set<String>> roles;
  private final String key;
  /** Holds the key, and after a dot who was chosen. Browsers share cookies between the ports of a machine, so each start has its own. */
  private final String cookie;

  /** @param roles the roles of each person by name */
  public InventedPersons(Map<String, Set<String>> roles) {
    this.roles = new LinkedHashMap<>(roles);
    key = random(KEY_BYTES);
    cookie = "invented-" + random(NAME_BYTES);
  }

  private static String random(int length) {
    byte[] bytes = new byte[length];
    new SecureRandom().nextBytes(bytes);
    return HexFormat.of().formatHex(bytes);
  }

  /** Reads a YAML file with a line for each person, such as {@code Lea: [LEAD]}. */
  public static InventedPersons read(Path file) throws IOException {
    JsonNode persons;
    try {
      persons = STRICT_YAML.readTree(file.toFile());
    } catch (JsonProcessingException unreadable) {
      // The two builds read YAML with different libraries, so neither names the library's words.
      throw new IllegalArgumentException(file + ": the persons cannot be read as YAML", unreadable);
    }
    Map<String, Set<String>> roles = new LinkedHashMap<>();
    if (persons != null && persons.isObject()) {
      persons.properties().forEach(person -> roles.put(person.getKey(), rolesOf(person.getValue())));
    }
    // A line that is no list of texts, such as Lea: LEAD or Lea: [yes], would let somebody in with other roles.
    if (persons == null || !persons.isObject() || roles.containsValue(null)) {
      throw new IllegalArgumentException(file + ": every line must name a person and a list of roles, such as Lea: [LEAD]");
    }
    return new InventedPersons(roles);
  }

  /** The roles of a list of texts, or null for anything else. */
  private static Set<String> rolesOf(JsonNode list) {
    if (!list.isArray() || !list.valueStream().allMatch(JsonNode::isTextual)) return null;
    Set<String> roles = new LinkedHashSet<>();
    list.forEach(role -> roles.add(role.textValue()));
    return roles;
  }

  /** Where to begin. Whoever knows this address may choose a person. */
  public String start() {
    return IN + "?key=" + key;
  }

  /** What the cookie says after the key, or null if the key is missing or wrong. */
  private String chosen(Request request) {
    String sent = request.cookie(cookie);
    if (sent == null) return null;
    String[] parts = Request.decode(sent).split("\\.", 2);
    return key.equals(parts[0]) ? parts.length == 2 ? parts[1] : "" : null;
  }

  @Override
  public Person person(Request request) {
    if (request.bringsToken()) return agent(request);
    refuseProxies(request);
    return person(chosen(request));
  }

  /** The key and the name take the place of what a provider would give to an agent. */
  @Override
  public Person agent(Request request) {
    refuseProxies(request);
    String sent = request.headers().get("authorization");
    if (sent == null) return null;
    String[] parts = sent.replaceFirst("(?i)^bearer +", "").split("\\.", 2);
    Person person = parts.length == 2 && key.equals(parts[0]) ? person(Request.decode(parts[1])) : null;
    if (person == null) throw new Problem(401, "The header Authorization must be Bearer, the key that the application has printed, a dot and the name of a person");
    return person;
  }

  /** What an agent sends to act for a person with this name. */
  public String bearer(String name) {
    return "Bearer " + key + "." + encode(name);
  }

  /** The person with this name, or null. */
  Person person(String name) {
    Set<String> own = name == null ? null : roles.get(name);
    if (own == null) return null;
    return new Person() {
      @Override
      public String name() {
        return name;
      }

      @Override
      public boolean has(String role) {
        return own.contains(role);
      }
    };
  }

  @Override
  public Set<String> paths() {
    return Set.of(IN, OUT);
  }

  @Override
  public Answer answer(Request request) {
    refuseProxies(request);
    boolean post = request.method().equals("POST");
    if (request.path().equals(OUT)) {
      if (!post) return new Answer(405, Map.of("Allow", "POST"), null);
      return leave(204, "/ui/", chosen(request) == null ? "" : key);
    }
    if (!post && !request.method().equals("GET")) return new Answer(405, Map.of("Allow", "GET, POST"), null);
    if (chosen(request) == null && !key.equals(request.parameter("key"))) {
      throw new Problem(403, "Open the address that the application has printed at its start. It holds the key");
    }
    // The key leaves the address, so that it does not stay in the history of the browser.
    if (!post && request.parameter("key") != null) {
      String person = chosen(request);
      return leave(303, IN + "?back=" + encode(request.back()), person == null ? key : key + "." + person);
    }
    if (!post) return choice(request.back());
    String name = request.parameter("person");
    if (name == null || !roles.containsKey(name)) throw Problem.invalid("There is no such person");
    return leave(303, request.back(), key + "." + name);
  }

  private Answer leave(int status, String to, String value) {
    return new Answer(status, Map.of("Location", to, "Set-Cookie", cookieOf(value)), null);
  }

  private String cookieOf(String value) {
    return cookie + "=" + encode(value) + "; Path=/; HttpOnly; SameSite=Lax";
  }

  private Answer choice(String back) {
    String buttons = roles.entrySet().stream().map(person ->
        "<form method=\"post\" action=\"%s?person=%s&amp;back=%s\"><button>%s</button> %s</form>\n".formatted(IN,
            encode(person.getKey()), encode(back), text(person.getKey()), text(String.join(", ", person.getValue()))))
        .collect(Collectors.joining());
    return new Answer(200, Map.of("Cache-Control", "no-store",
        "Content-Security-Policy", "default-src 'none'; form-action 'self'; base-uri 'none'; frame-ancestors 'none'"),
        """
        <!doctype html>
        <html lang="en">
        <meta charset="utf-8">
        <meta name="viewport" content="width=device-width">
        <title>Sign in</title>
        <h1>Who are you?</h1>
        <p>These persons are invented, to try the application. There is no password.</p>
        """ + buttons + "</html>\n");
  }

  private static void refuseProxies(Request request) {
    if (request.headers().keySet().stream().anyMatch(name -> PROXY.contains(name) || name.startsWith("x-forwarded-"))) {
      throw new Problem(403, "Invented persons are for this machine only, and this request came through a proxy");
    }
  }

  private static String encode(String text) {
    return URLEncoder.encode(text, StandardCharsets.UTF_8);
  }

  private static String text(String raw) {
    return raw.replace("&", "&amp;").replace("<", "&lt;").replace("\"", "&quot;");
  }
}
