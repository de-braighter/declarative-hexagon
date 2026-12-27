package cloud.debraighter.hexagon.examples;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.jwk.Curve;
import com.nimbusds.jose.jwk.ECKey;
import com.nimbusds.jose.jwk.JWK;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.ECKeyGenerator;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.Signature;
import java.time.Instant;
import java.util.Base64;
import java.util.Iterator;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A provider of OpenID Connect that answers as one shared case of the sign-in says: its document, its keys, its
 * answer of tokens and the ID token in it. What a case leaves out it answers as a provider that works. A token is
 * signed by hand, so a case may give it any header and any claims.
 */
final class SignInProvider implements AutoCloseable {
  static final String CLIENT = "expenses";
  static final String SECRET = "planted-client-secret";
  private static final ObjectMapper JSON = new ObjectMapper();
  private static final JsonNodeFactory NODES = JsonNodeFactory.instance;
  private static final Pattern PLACEHOLDER = Pattern.compile("\\{(issuer|secureIssuer|elsewhere|nonce|state|application|now)([+-]\\d+)?}");
  private static final Base64.Encoder BASE64URL = Base64.getUrlEncoder().withoutPadding();

  private static final RSAKey PUBLISHED = rsa("published");
  private static final RSAKey UNKNOWN = rsa("unknown");
  private static final ECKey PUBLISHED_EC = ec("published-ec");
  /** A key too short to trust, which neither build verifies with. */
  private static final RSAKey SHORT = rsa("short", 1024);
  /** The answer of the token endpoint to a client that does not prove itself. */
  private static final JsonNode REFUSED = NODES.objectNode().put("status", 401).put("type", "");
  /** Longer than both builds wait for an answer. */
  private static final long SILENCE_MILLISECONDS = 6_500;

  private final HttpServer server;
  /** The same provider at another port, where a redirect may lead to another destination. */
  private final HttpServer otherServer;
  final String elsewhere;
  private final JsonNode testCase;
  final String issuer;
  String application;
  String nonce;
  String challenge;
  String state;

  SignInProvider(JsonNode testCase) throws IOException {
    this.testCase = testCase;
    server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
    otherServer = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
    issuer = "http://localhost:" + server.getAddress().getPort();
    elsewhere = "http://localhost:" + otherServer.getAddress().getPort();
    for (HttpServer each : new HttpServer[] {server, otherServer}) {
      for (String place : new String[] {"", "/moved"}) {
        each.createContext(place + "/.well-known/openid-configuration",
            exchange -> answer(exchange, testCase.path("document"), this::document));
        each.createContext(place + "/keys", exchange -> answer(exchange, testCase.path("keys"), this::keys));
        each.createContext(place + "/token", this::token);
      }
      each.start();
    }
  }

  @Override
  public void close() {
    server.stop(0);
    otherServer.stop(0);
  }

  private interface Body {
    String of(JsonNode part) throws Exception;
  }

  /** Answers the part of the case: its status, its type and its text, or a body made of its changes. */
  private void answer(HttpExchange exchange, JsonNode part, Body made) throws IOException {
    try (exchange) {
      exchange.getRequestBody().readAllBytes();
      if (isDiverted(exchange, part)) return;
      String body = part.has("text") ? resolved(part.path("text").asText()) : made.of(part);
      send(exchange, part, body);
    } catch (Exception failure) {
      throw new IOException(failure);
    }
  }

  /**
   * Whether the part answers otherwise than with a body: by a redirect, or by silence past the timeout of both builds.
   * A redirect leads to the same place under {@code /moved}, after {@code redirects} hops at the place itself, or to
   * its {@code location}; with {@code stall} its own body stalls past the timeout.
   */
  private boolean isDiverted(HttpExchange exchange, JsonNode part) throws IOException, InterruptedException {
    String path = exchange.getRequestURI().getPath();
    String query = exchange.getRequestURI().getQuery();
    int hop = query == null ? 0 : Integer.parseInt(query.replace("hop=", ""));
    if (part.has("redirect") && !path.startsWith("/moved")) {
      String next = hop + 1 < part.path("redirects").asInt(1) ? issuer + path + "?hop=" + (hop + 1) : issuer + "/moved" + path;
      exchange.getResponseHeaders().set("Location", part.has("location") ? resolved(part.path("location").asText()) : next);
      boolean stalls = part.path("stall").asBoolean();
      exchange.sendResponseHeaders(part.path("redirect").asInt(), stalls ? 0 : -1);
      if (stalls) {
        exchange.getResponseBody().write('{');
        exchange.getResponseBody().flush();
        Thread.sleep(SILENCE_MILLISECONDS);
      }
      return true;
    }
    if (part.path("silent").asBoolean()) {
      Thread.sleep(SILENCE_MILLISECONDS);
      return true;
    }
    return false;
  }

  /** Sends the body with the status and the type of the part, in pieces with a pause between where it asks. */
  private static void send(HttpExchange exchange, JsonNode part, String body) throws IOException, InterruptedException {
    byte[] bytes = (body + " ".repeat(Math.max(0, part.path("padTo").asInt() - body.getBytes(StandardCharsets.UTF_8).length)))
        .getBytes(StandardCharsets.UTF_8);
    String type = part.path("type").asText("application/json");
    if (!type.isEmpty()) exchange.getResponseHeaders().set("Content-Type", type);
    int pieces = part.path("pieces").asInt(1);
    exchange.sendResponseHeaders(part.path("status").asInt(200), bytes.length == 0 ? -1 : pieces > 1 ? 0 : bytes.length);
    for (int piece = 0; piece < pieces && bytes.length > 0; piece++) {
      if (piece > 0) Thread.sleep(part.path("pauseMilliseconds").asLong());
      exchange.getResponseBody().write(bytes, bytes.length * piece / pieces, bytes.length * (piece + 1) / pieces - bytes.length * piece / pieces);
      exchange.getResponseBody().flush();
    }
  }

  private String document(JsonNode part) throws IOException {
    ObjectNode members = NODES.objectNode();
    members.put("issuer", "{issuer}");
    for (String endpoint : new String[] {"authorization_endpoint:authorize", "token_endpoint:token", "jwks_uri:keys",
        "end_session_endpoint:logout"}) {
      String[] named = endpoint.split(":");
      members.put(named[0], "{issuer}/" + named[1]);
    }
    members.set("response_types_supported", NODES.arrayNode().add("code"));
    members.set("subject_types_supported", NODES.arrayNode().add("public"));
    members.set("id_token_signing_alg_values_supported", NODES.arrayNode().add("RS256").add("ES256"));
    return JSON.writeValueAsString(resolved(changed(members, part.path("changes"))));
  }

  private String keys(JsonNode part) throws IOException {
    ArrayNode keys = NODES.arrayNode();
    if (part.has("list")) {
      for (JsonNode listed : part.path("list")) keys.add(keyOf(listed));
    } else {
      keys.add(publicKeyOf(PUBLISHED)).add(publicKeyOf(PUBLISHED_EC));
    }
    return JSON.writeValueAsString(NODES.objectNode().set("keys", keys));
  }

  /** A key of the list: one of the provider's own with changes, or the JSON that the case writes. */
  private JsonNode keyOf(JsonNode listed) throws IOException {
    if (!listed.has("key")) return listed.path("jwk");
    JWK key = switch (listed.path("key").asText()) {
      case "unknown" -> UNKNOWN;
      case "short" -> SHORT;
      case "published-ec" -> PUBLISHED_EC;
      default -> PUBLISHED;
    };
    return changed((ObjectNode) publicKeyOf(key), listed.path("changes"));
  }

  private static JsonNode publicKeyOf(JWK key) throws IOException {
    return JSON.readTree(key.toPublicJWK().toJSONString());
  }

  /** The answer of tokens, once the client proved itself and its verifier; anything else is refused. */
  private void token(HttpExchange exchange) throws IOException {
    try (exchange) {
      Map<String, String> asked = parameters(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
      String secret = exchange.getRequestHeaders().getFirst("Authorization");
      String own = "Basic " + Base64.getEncoder().encodeToString((CLIENT + ":" + SECRET).getBytes(StandardCharsets.UTF_8));
      if (!own.equals(secret) || challenge == null || !challenge.equals(sha256(asked.getOrDefault("code_verifier", "")))) {
        send(exchange, REFUSED, "");
        return;
      }
      JsonNode part = testCase.path("tokenAnswer");
      if (isDiverted(exchange, part)) return;
      String body = part.has("text") ? part.path("text").asText()
          : "{\"access_token\":\"planted-access-token\",\"token_type\":\"Bearer\",\"id_token\":\"{id_token}\"}";
      body = resolved(body).replace("{id_token}", idToken());
      send(exchange, part, body);
    } catch (GeneralSecurityException | InterruptedException failure) {
      throw new IOException(failure);
    }
  }

  /** The ID token of the case: its header and claims changed as it says, signed by the key it names. */
  String idToken() throws IOException, GeneralSecurityException {
    ObjectNode claims = personClaims().put("aud", CLIENT).put("nonce", "{nonce}");
    return token(testCase.path("idToken"), NODES.objectNode().put("alg", "RS256").put("kid", "published"), claims);
  }

  /** The access token of the case, made for the door of agents, or for the application where the case calls a resource. */
  String accessToken() throws IOException, GeneralSecurityException {
    ObjectNode header = NODES.objectNode().put("alg", "RS256").put("kid", "published").put("typ", "at+jwt");
    return token(testCase.path("accessToken"), header, personClaims().put("aud", testCase.has("call") ? "{application}" : "{application}/mcp"));
  }

  private static ObjectNode personClaims() {
    ObjectNode claims = NODES.objectNode().put("sub", "4711").put("name", "Sam Staff");
    claims.set("realm_access", NODES.objectNode().set("roles", NODES.arrayNode().add("STAFF")));
    return claims.put("iss", "{issuer}").put("iat", "{now}").put("exp", "{now+300}");
  }

  /** A token whose header and claims the part changes, signed by the key it names, or its text where it gives one. */
  private String token(JsonNode part, ObjectNode header, ObjectNode claims) throws IOException, GeneralSecurityException {
    if (part.has("text")) return resolved(part.path("text").asText());
    String spelling = part.path("spelling").asText("");
    JsonNode written = resolved(changed(header, part.path("header")));
    String signed = spelled(BASE64URL.encodeToString(JSON.writeValueAsBytes(spelling.equals("pairs") ? pairsOf(written) : written)), spelling)
        + "." + spelled(BASE64URL.encodeToString(JSON.writeValueAsBytes(resolved(changed(claims, part.path("claims"))))), spelling);
    String key = part.path("key").asText("published");
    String signature = key.equals("none") ? "" : BASE64URL.encodeToString(signatureOf(signed, key));
    return signed + "." + switch (spelling) {
      case "stray" -> signature + "!";
      case "signature-standard" -> standardOf(signature);
      default -> spelled(signature, spelling);
    };
  }

  /** A part in the spelling of the case: "standard" writes it in the alphabet of base64 instead of base64url. */
  private static String spelled(String part, String spelling) {
    return spelling.equals("standard") ? standardOf(part) : part;
  }

  private static String standardOf(String part) {
    return part.replace('-', '+').replace('_', '/');
  }

  /** The header as a list of its members' pairs, which Gson would read as an object. */
  private static JsonNode pairsOf(JsonNode header) {
    ArrayNode pairs = NODES.arrayNode();
    header.fields().forEachRemaining(member -> pairs.add(NODES.arrayNode().add(member.getKey()).add(member.getValue())));
    return pairs;
  }

  private static byte[] signatureOf(String signed, String key) throws GeneralSecurityException {
    try {
      Signature signature = key.equals("published-ec") ? Signature.getInstance("SHA256withECDSAinP1363Format")
          : Signature.getInstance("SHA256withRSA");
      signature.initSign(switch (key) {
        case "published-ec" -> PUBLISHED_EC.toPrivateKey();
        case "unknown" -> UNKNOWN.toPrivateKey();
        case "short" -> SHORT.toPrivateKey();
        default -> PUBLISHED.toPrivateKey();
      });
      signature.update(signed.getBytes(StandardCharsets.US_ASCII));
      return signature.sign();
    } catch (JOSEException failure) {
      throw new GeneralSecurityException(failure);
    }
  }

  /** The text that a case writes for a JSON null, since a null of its own takes a member away. */
  private static final String NULL = "{null}";

  /** The members with the changes of a case: a null takes a member away, any other value sets it, "{null}" to null. */
  private static ObjectNode changed(ObjectNode members, JsonNode changes) {
    for (Iterator<Map.Entry<String, JsonNode>> named = changes.fields(); named.hasNext(); ) {
      Map.Entry<String, JsonNode> change = named.next();
      if (change.getValue().isNull()) members.remove(change.getKey());
      else members.set(change.getKey(), change.getValue().deepCopy());
    }
    return members;
  }

  /** Every text with its placeholders filled in; a text that is only a time becomes its number of seconds. */
  private JsonNode resolved(JsonNode value) {
    if (value.isTextual() && value.asText().equals(NULL)) return NODES.nullNode();
    if (value.isTextual()) {
      Matcher time = PLACEHOLDER.matcher(value.asText());
      if (time.matches() && time.group(1).equals("now")) return NODES.numberNode(secondsOf(time.group(2)));
      return TextNode.valueOf(resolved(value.asText()));
    }
    if (value.isObject()) {
      ObjectNode resolved = NODES.objectNode();
      value.fields().forEachRemaining(member -> resolved.set(member.getKey(), resolved(member.getValue())));
      return resolved;
    }
    if (value.isArray()) {
      ArrayNode resolved = NODES.arrayNode();
      value.forEach(item -> resolved.add(resolved(item)));
      return resolved;
    }
    return value;
  }

  String resolved(String text) {
    return PLACEHOLDER.matcher(text).replaceAll(found -> Matcher.quoteReplacement(switch (found.group(1)) {
      case "issuer" -> issuer;
      case "elsewhere" -> elsewhere;
      case "secureIssuer" -> issuer.replaceFirst("^http:", "https:");
      case "nonce" -> String.valueOf(nonce);
      case "state" -> String.valueOf(state);
      case "application" -> String.valueOf(application);
      default -> String.valueOf(secondsOf(found.group(2)));
    }));
  }

  private static long secondsOf(String offset) {
    return Instant.now().getEpochSecond() + (offset == null ? 0 : Long.parseLong(offset));
  }

  static Map<String, String> parameters(String query) {
    Map<String, String> found = new TreeMap<>();
    for (String pair : query.split("&")) {
      String[] parts = pair.split("=", 2);
      if (parts.length == 2) found.put(parts[0], URLDecoder.decode(parts[1], StandardCharsets.UTF_8));
    }
    return found;
  }

  private static String sha256(String text) throws GeneralSecurityException {
    return BASE64URL.encodeToString(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.US_ASCII)));
  }

  private static RSAKey rsa(String name) {
    return rsa(name, 2048);
  }

  private static RSAKey rsa(String name, int bits) {
    try {
      return new RSAKeyGenerator(bits, true).keyID(name).generate();
    } catch (JOSEException failure) {
      throw new IllegalStateException(failure);
    }
  }

  private static ECKey ec(String name) {
    try {
      return new ECKeyGenerator(Curve.P_256).keyID(name).generate();
    } catch (JOSEException failure) {
      throw new IllegalStateException(failure);
    }
  }
}
