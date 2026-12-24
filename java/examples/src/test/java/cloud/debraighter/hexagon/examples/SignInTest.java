package cloud.debraighter.hexagon.examples;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cloud.debraighter.hexagon.mcp.McpDoor;
import cloud.debraighter.hexagon.messages.InMemoryBroker;
import cloud.debraighter.hexagon.rest.Server;
import cloud.debraighter.hexagon.security.OpenIdSignIn;
import cloud.debraighter.hexagon.security.Provider;
import cloud.debraighter.hexagon.start.Start;
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.PlainJWT;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.net.URLDecoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

/** Signs in at a provider that can also lie. Everything goes over HTTP, as a browser would do it. */
class SignInTest {
  private static final String CLIENT = "expenses";
  private static final String SECRET = "planted-client-secret";
  private static final HttpClient BROWSER = HttpClient.newBuilder().proxy(HttpClient.Builder.NO_PROXY).build();

  private static RSAKey published;
  private static RSAKey unknown;

  /** What is wrong with the ID token. */
  enum Token { RIGHT, WRONG_SIGNATURE, UNKNOWN_KEY, NONE, HS256_WITH_PUBLIC_KEY, OTHER_ISSUER, OTHER_AUDIENCE, EXPIRED,
    OTHER_NONCE, NO_NONCE, OTHER_PARTY, MISSING }

  private HttpServer provider;
  private String issuer;
  private Server application;
  private Token token = Token.RIGHT;
  private String nonce;
  private String challenge;
  private String lastToken;
  private Map<String, String> tokenRequest;
  private boolean keys = true;
  private String discoveredIssuer;
  private String discoveredTokens;
  private final List<String> answers = new ArrayList<>();

  @BeforeAll
  static void makeKeys() throws JOSEException {
    published = new RSAKeyGenerator(2048).keyID("published").generate();
    unknown = new RSAKeyGenerator(2048).keyID("unknown").generate();
  }

  @BeforeEach
  void start() throws Exception {
    provider = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
    issuer = "http://localhost:" + provider.getAddress().getPort();
    discoveredIssuer = issuer;
    provider.createContext("/.well-known/openid-configuration", exchange -> answer(exchange, """
        {"issuer":"%1$s","authorization_endpoint":"%2$s/authorize","token_endpoint":"%3$s/token","jwks_uri":"%2$s/keys",
        "end_session_endpoint":"%2$s/logout","response_types_supported":["code"],"subject_types_supported":["public"],
        "id_token_signing_alg_values_supported":["RS256","HS256","none"]}""".formatted(discoveredIssuer, issuer, discoveredTokens == null ? issuer : discoveredTokens)));
    provider.createContext("/keys", exchange -> {
      if (keys) answer(exchange, new JWKSet(published.toPublicJWK()).toString());
      else exchange.close();
    });
    provider.createContext("/token", this::token);
    provider.start();
    int port;
    try (ServerSocket free = new ServerSocket(0)) {
      port = free.getLocalPort();
    }
    URI address = URI.create("http://localhost:" + port);
    application = Start.start(Path.of("../../example/expenses/weave.yaml"), port, UUID.randomUUID().toString(),
        new InMemoryBroker(), new OpenIdSignIn(new Provider(URI.create(issuer), CLIENT, SECRET, "realm_access.roles", address)), List.of(McpDoor.aspect()));
  }

  @AfterEach
  void stop() {
    if (application != null) application.close();
    provider.stop(0);
  }

  private static void answer(HttpExchange exchange, String json) throws IOException {
    byte[] body = json.getBytes(StandardCharsets.UTF_8);
    exchange.getResponseHeaders().set("Content-Type", "application/json");
    exchange.sendResponseHeaders(200, body.length);
    exchange.getResponseBody().write(body);
    exchange.close();
  }

  private void token(HttpExchange exchange) throws IOException {
    tokenRequest = parameters(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
    String secret = exchange.getRequestHeaders().getFirst("Authorization");
    boolean known = secret != null && secret.equals("Basic " + Base64.getEncoder().encodeToString((CLIENT + ":" + SECRET).getBytes()));
    if (!known || !sha256(tokenRequest.get("code_verifier")).equals(challenge)) {
      exchange.sendResponseHeaders(401, -1);
      exchange.close();
      return;
    }
    challenge = null; // a code counts once
    lastToken = idToken();
    answer(exchange, "{\"access_token\":\"planted-access-token\",\"token_type\":\"Bearer\""
        + (token == Token.MISSING ? "}" : ",\"id_token\":\"" + lastToken + "\"}"));
  }

  private static String sha256(String text) {
    try {
      return Base64.getUrlEncoder().withoutPadding()
          .encodeToString(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.US_ASCII)));
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }

  private String idToken() {
    var claims = new JWTClaimsSet.Builder().subject("4711").claim("name", "Sam Staff")
        .claim("realm_access", Map.of("roles", List.of("STAFF", "planted-other-role")))
        .issuer(token == Token.OTHER_ISSUER ? "http://localhost:1" : issuer)
        .audience(token == Token.OTHER_AUDIENCE ? "another" : CLIENT)
        .issueTime(Date.from(Instant.now().minusSeconds(token == Token.EXPIRED ? 7200 : 0)))
        .expirationTime(Date.from(Instant.now().plusSeconds(token == Token.EXPIRED ? -3600 : 300)));
    if (token == Token.OTHER_PARTY) claims.claim("azp", "another");
    if (token != Token.NO_NONCE) claims.claim("nonce", token == Token.OTHER_NONCE ? "another" : nonce);
    try {
      if (token == Token.NONE) return new PlainJWT(claims.build()).serialize();
      if (token == Token.HS256_WITH_PUBLIC_KEY) {
        var jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.HS256).keyID("published").build(), claims.build());
        jwt.sign(new MACSigner(published.toRSAPublicKey().getEncoded()));
        return jwt.serialize();
      }
      RSAKey key = token == Token.UNKNOWN_KEY || token == Token.WRONG_SIGNATURE ? unknown : published;
      String name = token == Token.WRONG_SIGNATURE ? "published" : key.getKeyID();
      var jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(name).build(), claims.build());
      jwt.sign(new RSASSASigner(key));
      return jwt.serialize();
    } catch (JOSEException e) {
      throw new IllegalStateException(e);
    }
  }

  private static Map<String, String> parameters(String query) {
    Map<String, String> found = new TreeMap<>();
    for (String pair : query.split("&")) {
      String[] parts = pair.split("=", 2);
      found.put(parts[0], URLDecoder.decode(parts[1], StandardCharsets.UTF_8));
    }
    return found;
  }

  private HttpResponse<String> send(String method, String path, String... headers) throws Exception {
    var request = HttpRequest.newBuilder(application.uri().resolve(path)).method(method, BodyPublishers.noBody());
    if (headers.length > 0) request.headers(headers);
    var answer = BROWSER.send(request.build(), BodyHandlers.ofString());
    answers.add(answer.headers().map() + answer.body());
    return answer;
  }

  private static String cookie(HttpResponse<?> answer) {
    return answer.headers().firstValue("Set-Cookie").orElseThrow().split(";")[0];
  }

  /** Goes to the provider, and notes what it would note. Returns the cookie and the state. */
  private String[] leaveForTheProvider() throws Exception {
    var answer = send("GET", "/sign-in?back=/ui/%23/expenses");
    assertEquals(303, answer.statusCode());
    URI there = URI.create(answer.headers().firstValue("Location").orElseThrow());
    assertEquals(issuer + "/authorize", there.toString().split("\\?")[0]);
    Map<String, String> asked = parameters(there.getRawQuery());
    assertEquals("S256", asked.get("code_challenge_method"));
    assertEquals(application.uri() + "/sign-in/callback", asked.get("redirect_uri"));
    nonce = asked.get("nonce");
    challenge = asked.get("code_challenge");
    return new String[] {cookie(answer), asked.get("state")};
  }

  private HttpResponse<String> comeBack(String cookie, String state) throws Exception {
    return send("GET", "/sign-in/callback?code=planted-code&state=" + state, "Cookie", cookie);
  }

  private String session() throws Exception {
    String[] started = leaveForTheProvider();
    var answer = comeBack(started[0], started[1]);
    assertEquals(303, answer.statusCode(), answer::body);
    assertEquals("/ui/#/expenses", answer.headers().firstValue("Location").orElseThrow());
    return cookie(answer);
  }

  @Test
  void aPersonSignsInActsAndSignsOut() throws Exception {
    String session = session();
    assertEquals(200, send("GET", "/expenses", "Cookie", session).statusCode());
    assertEquals(403, send("POST", "/policies", "Cookie", session, "Origin", application.uri().toString()).statusCode());
    assertTrue(send("GET", "/ui/person.json", "Cookie", session).body().contains("\"name\":\"Sam Staff\""));
    var out = send("POST", "/sign-out", "Cookie", session, "Origin", application.uri().toString());
    assertEquals(204, out.statusCode());
    assertTrue(out.headers().firstValue("Location").orElseThrow().startsWith(issuer + "/logout?"));
    assertEquals(401, send("GET", "/expenses", "Cookie", session).statusCode());
  }

  @ParameterizedTest
  @EnumSource(value = Token.class, mode = EnumSource.Mode.EXCLUDE, names = "RIGHT")
  void aForgedTokenOpensNothing(Token forged) throws Exception {
    token = forged;
    String[] started = leaveForTheProvider();
    var answer = comeBack(started[0], started[1]);
    assertEquals(502, answer.statusCode());
    assertTrue(answer.headers().firstValue("Set-Cookie").isEmpty());
    assertEquals(401, send("GET", "/expenses", "Cookie", started[0]).statusCode());
  }

  @Test
  void aStateCountsOnceAndForOneBrowserOnly() throws Exception {
    String[] mine = leaveForTheProvider();
    String[] theirs = leaveForTheProvider();
    assertEquals(400, comeBack(mine[0], theirs[1]).statusCode());
    assertEquals(303, comeBack(theirs[0], theirs[1]).statusCode());
    assertEquals(400, comeBack(theirs[0], theirs[1]).statusCode());
    assertEquals(400, comeBack(theirs[0] + "x", theirs[1]).statusCode());
    assertEquals(400, comeBack("other=1", theirs[1]).statusCode());
    assertEquals(400, send("GET", "/sign-in/callback").statusCode());
  }

  @Test
  void whatTheProviderRefusesOpensNothing() throws Exception {
    String[] started = leaveForTheProvider();
    var answer = send("GET", "/sign-in/callback?error=access_denied&error_description=%3Cb%3E&state=" + started[1], "Cookie", started[0]);
    assertEquals(403, answer.statusCode());
    assertFalse(answer.body().contains("<b>"));
    started = leaveForTheProvider();
    String other = "&iss=http%3A%2F%2Flocalhost%3A1";
    assertEquals(400, comeBack(started[0], started[1] + other).statusCode());
  }

  @Test
  void aSessionFromBeforeIsNotTheOneAfterwards() throws Exception {
    String before = session();
    String[] started = leaveForTheProvider();
    var answer = comeBack(before + "; " + started[0], started[1]);
    assertNotEquals(before, cookie(answer));
    assertEquals(401, send("GET", "/expenses", "Cookie", before).statusCode());
    assertEquals(401, send("GET", "/expenses", "Cookie", "session=chosen-by-somebody").statusCode());
  }

  @ParameterizedTest
  @ValueSource(strings = {"http://evil.example", "https://localhost", "null", ""})
  void aChangeFromElsewhereIsRefused(String origin) throws Exception {
    String session = session();
    String[] headers = origin.isEmpty() ? new String[] {"Cookie", session} : new String[] {"Cookie", session, "Origin", origin};
    assertEquals(403, send("DELETE", "/expenses/1", headers).statusCode());
    assertEquals(403, send("POST", "/sign-out", headers).statusCode());
    assertEquals(200, send("GET", "/expenses", "Cookie", session).statusCode());
  }

  /** The way back may lead only to where the application lives. */
  @Test
  void anotherNameIsNotAnswered() throws Exception {
    URI other = URI.create(application.uri().toString().replace("localhost", "127.0.0.1"));
    assertEquals(421, BROWSER.send(HttpRequest.newBuilder(other.resolve("/ui/")).build(), BodyHandlers.ofString()).statusCode());
  }

  @Test
  void aProviderWithAnotherNameIsFoundAtTheStart() {
    discoveredIssuer = "http://localhost:1";
    var settings = new Provider(URI.create(issuer), CLIENT, SECRET, "roles", application.uri());
    var error = assertThrows(IOException.class, () -> new OpenIdSignIn(settings));
    assertFalse(error.getMessage().contains(SECRET));
  }

  @Test
  void aProviderThatWouldGetTheSecretUnencryptedIsNotUsed() {
    discoveredTokens = "http://id.example";
    var settings = new Provider(URI.create(issuer), CLIENT, SECRET, "roles", application.uri());
    var error = assertThrows(IOException.class, () -> new OpenIdSignIn(settings));
    assertTrue(error.getMessage().contains("its token_endpoint must start with https://"), error::getMessage);
  }

  /** Nothing is kept for somebody who only starts, so many of them cannot push out one who is about to finish. */
  @Test
  void manyWhoStartDoNotDisturb() throws Exception {
    String[] mine = leaveForTheProvider();
    String[] asked = {nonce, challenge};
    for (int i = 0; i < 200; i++) leaveForTheProvider();
    nonce = asked[0];
    challenge = asked[1];
    assertEquals(303, comeBack(mine[0], mine[1]).statusCode());
    String endless = send("GET", "/sign-in?back=/" + "a".repeat(100_000)).headers().firstValue("Set-Cookie").orElseThrow();
    assertTrue(endless.length() < 1_000, () -> "" + endless.length());
  }

  @Test
  void nothingSecretLeavesTheApplication() throws Exception {
    PrintStream out = System.out;
    PrintStream err = System.err;
    ByteArrayOutputStream log = new ByteArrayOutputStream();
    System.setOut(new PrintStream(log, true, StandardCharsets.UTF_8));
    System.setErr(new PrintStream(log, true, StandardCharsets.UTF_8));
    List<String> secrets = new ArrayList<>(List.of(SECRET, "planted-access-token", "planted-other-role", "planted-code"));
    try {
      String session = session();
      secrets.addAll(List.of(lastToken, tokenRequest.get("code_verifier")));
      for (String path : List.of("/expenses", "/ui/person.json", "/ui/app.json", "/ui/")) send("GET", path, "Cookie", session);
      send("POST", "/sign-out", "Cookie", session, "Origin", application.uri().toString());
      token = Token.WRONG_SIGNATURE;
      String[] started = leaveForTheProvider();
      comeBack(started[0], started[1]);
      secrets.addAll(List.of(lastToken, tokenRequest.get("code_verifier")));
    } finally {
      System.setOut(out);
      System.setErr(err);
    }
    String everything = answers + log.toString(StandardCharsets.UTF_8);
    assertTrue(log.toString(StandardCharsets.UTF_8).contains("A sign-in has failed"));
    assertEquals("", secrets.stream().filter(everything::contains).collect(Collectors.joining(", ")));
  }

  // An agent brings an access token of the same provider.

  /** The claims of a token that counts, which a test may spoil. */
  private JWTClaimsSet.Builder access() {
    return new JWTClaimsSet.Builder().subject("4711").claim("name", "Sam Staff").claim("azp", "an-agent").claim("typ", "Bearer")
        .claim("realm_access", Map.of("roles", List.of("STAFF"))).issuer(issuer).audience(List.of("account", application.uri() + "/mcp"))
        .issueTime(new Date()).expirationTime(Date.from(Instant.now().plusSeconds(300)));
  }

  private static String signed(JWTClaimsSet.Builder claims, RSAKey key, String name, String type) throws JOSEException {
    var jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(name).type(new JOSEObjectType(type)).build(), claims.build());
    jwt.sign(new RSASSASigner(key));
    return jwt.serialize();
  }

  private static String signed(JWTClaimsSet.Builder claims) throws JOSEException {
    return signed(claims, published, "published", "JWT");
  }

  private HttpResponse<String> ask(String path, String method, String... headers) throws Exception {
    var message = Mcp.message(method, Mcp.JSON.createObjectNode());
    var request = HttpRequest.newBuilder(application.uri().resolve(path)).POST(BodyPublishers.ofString(message.toString()));
    new Mcp(null, null).headers(message).forEach((name, value) -> {
      if (!name.equals("host")) request.header(name, value);
    });
    if (headers.length > 0) request.headers(headers);
    return BROWSER.send(request.build(), BodyHandlers.ofString());
  }

  private List<String> tools(String... headers) throws Exception {
    var answer = ask("/mcp", "tools/list", headers);
    assertEquals(200, answer.statusCode(), answer::body);
    return Mcp.JSON.readTree(answer.body()).path("result").path("tools").findValuesAsText("name").stream()
        .filter(name -> name.matches("(expenses|policies)_.*")).toList();
  }

  @Test
  void anAgentActsForThePersonOfItsToken() throws Exception {
    String token = signed(access());
    List<String> own = List.of("expenses_list", "expenses_create", "expenses_read", "expenses_update", "expenses_delete", "policies_list", "policies_read");
    assertEquals(own, tools("Authorization", "Bearer " + token));
    assertEquals(own, tools("Authorization", "bearer " + token, "Cookie", session()), "a cookie beside it changes nothing");
    for (String type : List.of("at+jwt", "application/at+jwt")) {
      assertEquals(own, tools("Authorization", "Bearer " + signed(access(), published, "published", type)));
    }
    String subject = access().build().getSubject();
    assertEquals(own, tools("Authorization", "Bearer " + signed(access().claim("oid", subject).claim("scp", "openid"))), "a person whose provider writes the subject twice");
    assertEquals(3, tools("Authorization", "Bearer " + signed(access().claim("realm_access", null))).size(), "somebody without a role");
    assertEquals(401, send("GET", "/expenses", "Authorization", "Bearer " + token).statusCode(), "it counts for agents only");
  }

  enum Access { MISSING, NO_TOKEN, BASIC, IN_THE_QUERY, COOKIE, OTHER_KEY, UNKNOWN_KEY, NONE, HS256_WITH_PUBLIC_KEY, OTHER_ISSUER, OTHER_AUDIENCE,
    NO_AUDIENCE, EXPIRED, NOT_YET, ENDLESS, ID_TOKEN, ID_TOKEN_FOR_HERE, ID_TOKEN_BY_TYPE, OF_A_PROGRAM, OF_A_PROGRAM_WITH_AN_ID, OF_A_SERVICE_ACCOUNT, OF_NOBODY, OTHER_TYPE }

  @ParameterizedTest
  @EnumSource(Access.class)
  void whatIsNoTokenForHereOpensNothing(Access wrong) throws Exception {
    Date before = Date.from(Instant.now().minusSeconds(3600));
    Date later = Date.from(Instant.now().plusSeconds(3600));
    String right = signed(access());
    String session = session(); // with a real ID token
    String token = switch (wrong) {
      case MISSING, IN_THE_QUERY, COOKIE -> null;
      case NO_TOKEN -> "abc";
      case BASIC -> right;
      case OTHER_KEY -> signed(access(), unknown, "published", "JWT");
      case UNKNOWN_KEY -> signed(access(), unknown, "unknown", "JWT");
      case NONE -> new PlainJWT(access().build()).serialize();
      case HS256_WITH_PUBLIC_KEY -> {
        var jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.HS256).keyID("published").build(), access().build());
        jwt.sign(new MACSigner(published.toRSAPublicKey().getEncoded()));
        yield jwt.serialize();
      }
      case OTHER_ISSUER -> signed(access().issuer("http://localhost:1"));
      case OTHER_AUDIENCE -> signed(access().audience(List.of(application.uri().toString(), CLIENT, application.uri() + "/mcp/")));
      case NO_AUDIENCE -> signed(access().audience((String) null));
      case EXPIRED -> signed(access().expirationTime(before));
      case NOT_YET -> signed(access().notBeforeTime(later));
      case ENDLESS -> signed(access().expirationTime(null));
      case ID_TOKEN -> lastToken;
      case ID_TOKEN_FOR_HERE -> signed(access().claim("typ", null).claim("nonce", "n"));
      case ID_TOKEN_BY_TYPE -> signed(access().claim("typ", "ID"));
      case OF_A_PROGRAM -> signed(access().subject("an-agent"));
      case OF_A_PROGRAM_WITH_AN_ID -> signed(access().claim("oid", "4711"));
      case OF_A_SERVICE_ACCOUNT -> signed(access().claim("preferred_username", "service-account-an-agent"));
      case OF_NOBODY -> signed(access().subject(null));
      case OTHER_TYPE -> signed(access(), published, "published", "logout+jwt");
    };
    String[] headers = wrong == Access.COOKIE ? new String[] {"Cookie", session}
        : token == null ? new String[0] : new String[] {"Authorization", (wrong == Access.BASIC ? "Basic " : "Bearer ") + token};
    for (int time = 0; time < 3; time++) {
      var answer = ask(wrong == Access.IN_THE_QUERY ? "/mcp?access_token=" + right : "/mcp", "tools/list", headers);
      assertEquals(401, answer.statusCode(), answer::body);
      assertFalse(answer.body().contains("policies"));
      assertTrue(answer.headers().firstValue("WWW-Authenticate").orElseThrow()
          .endsWith("resource_metadata=\"" + application.uri() + "/.well-known/oauth-protected-resource/mcp\""));
    }
    assertEquals(200, ask("/mcp", "tools/list", "Authorization", "Bearer " + right).statusCode(), "and nobody else is kept out");
  }

  @Test
  void twoWithTheSameNameAreCountedApart() throws Exception {
    String token = "Bearer " + signed(access());
    var calls = Mcp.JSON.createObjectNode().put("name", "policies_list");
    int last = 200;
    for (int call = 0; call <= 600 && last == 200; call++) last = askFor(calls, token);
    assertEquals(429, last);
    assertEquals(200, askFor(calls, "Bearer " + signed(access().subject("4712"))));
  }

  private int askFor(com.fasterxml.jackson.databind.node.ObjectNode call, String token) throws Exception {
    var message = Mcp.message("tools/call", call.deepCopy());
    var request = HttpRequest.newBuilder(application.uri().resolve("/mcp")).POST(BodyPublishers.ofString(message.toString()));
    new Mcp(null, null).headers(message).forEach((name, value) -> {
      if (!name.equals("host")) request.header(name, value);
    });
    return BROWSER.send(request.header("Authorization", token).build(), BodyHandlers.ofString()).statusCode();
  }

  @Test
  void anAgentFindsTheWayToTheProvider() throws Exception {
    var answer = send("GET", "/.well-known/oauth-protected-resource/mcp");
    assertEquals(200, answer.statusCode());
    var said = Mcp.JSON.readTree(answer.body());
    assertEquals(application.uri() + "/mcp", said.get("resource").asText());
    assertEquals(issuer, said.path("authorization_servers").path(0).asText());
    assertEquals(405, send("PUT", "/.well-known/oauth-protected-resource/mcp").statusCode());
  }

  @Test
  void withoutTheKeysOfTheProviderNobodyCanSayWhetherATokenCounts() throws Exception {
    keys = false;
    for (int time = 0; time < 4; time++) assertEquals(503, ask("/mcp", "tools/list", "Authorization", "Bearer " + signed(access())).statusCode());
  }
}
