package cloud.debraighter.hexagon.start;

import cloud.debraighter.hexagon.Person;
import cloud.debraighter.hexagon.Problem;
import cloud.debraighter.hexagon.SignIn;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.dataformat.yaml.YAMLMapper;
import java.io.IOException;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Persons to try an application with, before there is a real sign-in. Nobody proves anything: whoever
 * reaches the application chooses who to be. So it serves this machine only, never people elsewhere.
 */
public final class InventedPersons implements SignIn {
  private static final String IN = "/sign-in";
  private static final String OUT = "/sign-out";
  private static final String COOKIE = "invented-person";
  /** What a proxy adds. Behind one, the address of this machine no longer keeps strangers out. */
  private static final Set<String> PROXY = Set.of("forwarded", "via", "x-real-ip");

  private final Map<String, Set<String>> roles;

  /** @param roles the roles of each person by name */
  public InventedPersons(Map<String, Set<String>> roles) {
    this.roles = new LinkedHashMap<>(roles);
  }

  /** Reads a YAML file with a line for each person, such as {@code Lea: [LEAD]}. */
  static InventedPersons read(Path file) throws IOException {
    return new InventedPersons(
        new YAMLMapper().readValue(file.toFile(), new TypeReference<LinkedHashMap<String, Set<String>>>() {}));
  }

  @Override
  public Person person(Request request) {
    refuseProxies(request);
    String name = cookie(request.headers().getOrDefault("cookie", ""));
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
    Map<String, String> asked = query(request.query());
    String back = local(asked.get("back"));
    boolean post = request.method().equals("POST");
    if (request.path().equals(OUT)) {
      if (!post) return new Answer(405, Map.of("Allow", "POST"), null);
      return leave(IN, "; Max-Age=0", "");
    }
    if (request.method().equals("GET")) return choice(back);
    if (!post) return new Answer(405, Map.of("Allow", "GET, POST"), null);
    String name = asked.get("person");
    if (name == null || !roles.containsKey(name)) throw Problem.invalid("There is no such person");
    return leave(back, "", encode(name));
  }

  private static Answer leave(String to, String more, String value) {
    return new Answer(303, Map.of("Location", to,
        "Set-Cookie", COOKIE + "=" + value + "; Path=/; HttpOnly; SameSite=Lax" + more), null);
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

  /** Only a path of this application, so that a link cannot lead elsewhere. */
  private static String local(String back) {
    return back != null && back.matches("/([^/\\\\\\p{Cntrl}][^\\\\\\p{Cntrl}]*)?") ? back : "/ui/";
  }

  private static String cookie(String header) {
    for (String pair : header.split(";")) {
      String[] parts = pair.strip().split("=", 2);
      if (parts[0].equals(COOKIE) && parts.length == 2) return decode(parts[1]);
    }
    return null;
  }

  private static Map<String, String> query(String raw) {
    Map<String, String> query = new LinkedHashMap<>();
    if (raw == null) return query;
    for (String pair : raw.split("&")) {
      String[] parts = pair.split("=", 2);
      query.put(decode(parts[0]), parts.length == 2 ? decode(parts[1]) : "");
    }
    return query;
  }

  private static String encode(String text) {
    return URLEncoder.encode(text, StandardCharsets.UTF_8);
  }

  private static String decode(String text) {
    try {
      return URLDecoder.decode(text, StandardCharsets.UTF_8);
    } catch (IllegalArgumentException e) {
      throw Problem.invalid("The request is not encoded as a URL");
    }
  }

  private static String text(String raw) {
    return raw.replace("&", "&amp;").replace("<", "&lt;").replace("\"", "&quot;");
  }
}
