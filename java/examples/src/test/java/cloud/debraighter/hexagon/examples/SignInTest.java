package cloud.debraighter.hexagon.examples;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cloud.debraighter.hexagon.SignIn;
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
import java.util.Set;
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

/** The sign-in of the Java build, with what only it has: a door for agents and the page that names the person. */
class SignInTest extends SignInSuite {
  private Server server;

  @Override
  void startApplication(Path weave, String issuer, URI address) throws Exception {
    server = Start.start(weave, address.getPort(), UUID.randomUUID().toString(), new InMemoryBroker(),
        new OpenIdSignIn(new Provider(URI.create(issuer), CLIENT, SECRET, "realm_access.roles", address)), List.of(McpDoor.aspect()));
  }

  @Override
  void stopApplication() {
    if (server != null) server.close();
  }

  @Override
  String refusalAtStart(String issuer, URI address) {
    var settings = new Provider(URI.create(issuer), CLIENT, SECRET, "roles", address);
    return assertThrows(IOException.class, () -> new OpenIdSignIn(settings)).getMessage();
  }

  @Override
  String logDuring(Steps steps) throws Exception {
    PrintStream out = System.out;
    PrintStream err = System.err;
    ByteArrayOutputStream log = new ByteArrayOutputStream();
    System.setOut(new PrintStream(log, true, StandardCharsets.UTF_8));
    System.setErr(new PrintStream(log, true, StandardCharsets.UTF_8));
    try {
      steps.run();
    } finally {
      System.setOut(out);
      System.setErr(err);
    }
    return log.toString(StandardCharsets.UTF_8);
  }

  @Test
  void thePageNamesThePerson() throws Exception {
    assertTrue(send("GET", "/ui/person.json", "Cookie", session()).body().contains("\"name\":\"Sam Staff\""));
  }

  // An agent brings an access token of the same provider.

  /** The claims of a token that counts, which a test may spoil. */
  private JWTClaimsSet.Builder access() {
    return new JWTClaimsSet.Builder().subject("4711").claim("name", "Sam Staff").claim("azp", "an-agent").claim("typ", "Bearer")
        .claim("realm_access", Map.of("roles", List.of("STAFF"))).issuer(issuer).audience(List.of("account", application + "/mcp"))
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
    var request = HttpRequest.newBuilder(application.resolve(path)).POST(BodyPublishers.ofString(message.toString()));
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

  @Test
  void anAdmittedProgramActsInItsOwnName() throws Exception {
    var signIn = new OpenIdSignIn(new Provider(URI.create(issuer), CLIENT, SECRET, "realm_access.roles", application, Map.of("an-agent", Set.of("LEAD"))));
    String token = signed(access().subject("a0b1").claim("preferred_username", "service-account-an-agent"));
    var program = signIn.agent(new SignIn.Request("POST", "/mcp", null, Map.of("authorization", "Bearer " + token)));
    assertEquals("an-agent", program.name(), "and not the name in its token");
    assertEquals("program:an-agent", program.id());
    assertTrue(program.has("LEAD"));
    assertFalse(program.has("STAFF"), "the roles in its token do not count");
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
      case OTHER_AUDIENCE -> signed(access().audience(List.of(application.toString(), CLIENT, application + "/mcp/")));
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
          .endsWith("resource_metadata=\"" + application + "/.well-known/oauth-protected-resource/mcp\""));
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
    var request = HttpRequest.newBuilder(application.resolve("/mcp")).POST(BodyPublishers.ofString(message.toString()));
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
    assertEquals(application + "/mcp", said.get("resource").asText());
    assertEquals(issuer, said.path("authorization_servers").path(0).asText());
    assertEquals(405, send("PUT", "/.well-known/oauth-protected-resource/mcp").statusCode());
  }

  @Test
  void withoutTheKeysOfTheProviderNobodyCanSayWhetherATokenCounts() throws Exception {
    keys = false;
    for (int time = 0; time < 4; time++) assertEquals(503, ask("/mcp", "tools/list", "Authorization", "Bearer " + signed(access())).statusCode());
  }
}
