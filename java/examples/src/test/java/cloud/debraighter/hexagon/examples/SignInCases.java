package cloud.debraighter.hexagon.examples;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.DynamicTest.dynamicTest;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.DynamicTest;

/**
 * The shared cases of the sign-in at a provider of OpenID Connect: what a provider answers, case by case, and what
 * the application then answers to the browser and writes about a failure. The Java build writes the answers with
 * -Dconformance.write=true, for a person to review; the Node.js build must give the same ones.
 */
final class SignInCases {
  static final Path ROOT = Path.of("../..").toAbsolutePath().normalize();
  private static final Path CASES = ROOT.resolve("conformance/sign-in");
  /** The programs that the application of every case admits, so each case shows who is taken for one of them. */
  static final String PROGRAMS = "approval-robot=LEAD;importer=STAFF";
  static final Path EXPENSES = ROOT.resolve("example/expenses/weave.yaml");
  private static final ObjectMapper JSON = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT);
  private static final HttpClient BROWSER = HttpClient.newBuilder().proxy(HttpClient.Builder.NO_PROXY).build();
  private static final String FAILED = "A sign-in has failed";
  private static final String BACK = "code=planted-code&state={state}";

  private SignInCases() {}

  /** Starts the application with its sign-in at the issuer, for persons who reach it at the address. */
  interface Starter {
    Started start(String issuer, URI address) throws Exception;
  }

  interface Started extends AutoCloseable {
    /** What the application wrote since it started, to its output and its errors. */
    String log() throws Exception;

    @Override
    void close() throws Exception;
  }

  static Stream<DynamicTest> tests(Starter starter, boolean write) throws IOException {
    return tests(starter, write, 1);
  }

  /**
   * @param atOnce how many cases run at the same time. A case of a provider that waits takes seconds, so a build that
   *     runs as its own process asks several at once; one that shares this process with the test, and its output,
   *     asks one after the other.
   */
  static Stream<DynamicTest> tests(Starter starter, boolean write, int atOnce) throws IOException {
    JsonNode cases = JSON.readTree(CASES.resolve("cases.json").toFile());
    Path file = CASES.resolve("answers.json");
    ObjectNode written = JSON.createObjectNode();
    JsonNode expected = write ? null : JSON.readTree(file.toFile());
    ExecutorService runner = Executors.newFixedThreadPool(atOnce);
    Map<String, Future<JsonNode>> answersByName = new LinkedHashMap<>();
    for (JsonNode testCase : cases.path("cases")) {
      answersByName.put(testCase.path("name").asText(), runner.submit(() -> answerOf(starter, testCase)));
    }
    runner.shutdown();
    Stream<DynamicTest> tests = StreamSupport.stream(cases.path("cases").spliterator(), false).map(testCase -> dynamicTest(
        testCase.path("name").asText(), () -> {
          JsonNode answer = answersByName.get(testCase.path("name").asText()).get();
          if (write) {
            written.set(testCase.path("name").asText(), answer);
          } else {
            assertEquals(expected.path(testCase.path("name").asText()), answer);
          }
        }));
    if (!write) return tests;
    return Stream.concat(tests, Stream.of(dynamicTest("write the answers",
        () -> Files.writeString(file, JSON.writeValueAsString(written) + "\n"))));
  }

  /** What the application answers to the case: its refusal at the start, or each step of the sign-in. */
  private static JsonNode answerOf(Starter starter, JsonNode testCase) throws Exception {
    ObjectNode answer = JSON.createObjectNode();
    try (SignInProvider provider = new SignInProvider(testCase)) {
      URI address = URI.create("http://localhost:" + freePort());
      provider.application = address.toString();
      Started started;
      try {
        started = starter.start(provider.issuer, address);
      } catch (IOException refused) {
        return answer.put("start", placeheld(refused.getMessage(), provider));
      }
      try (started) {
        answer.put("start", "started");
        if (testCase.has("call")) answer.put("call", callAnswerOf(provider, address, testCase));
        else if (testCase.has("accessToken")) answer.put("agent", agentAnswerOf(provider, address, testCase));
        else signIn(provider, address, testCase, answer);
        answer.put("failure", failureOf(started.log()));
      }
    }
    return answer;
  }

  /** Goes to the provider and comes back, as a browser does, and asks with the session where one was made. */
  private static void signIn(SignInProvider provider, URI address, JsonNode testCase, ObjectNode answer) throws Exception {
    var leave = send(address, "GET", "/sign-in?back=/ui/%23/expenses");
    String there = leave.headers().firstValue("Location").orElse("");
    Map<String, String> asked = SignInProvider.parameters(there.contains("?") ? there.substring(there.indexOf('?') + 1) : "");
    provider.state = asked.get("state");
    provider.nonce = asked.get("nonce");
    provider.challenge = asked.get("code_challenge");
    answer.put("leave", leave.statusCode() + " " + placeheld(there, provider));
    String cookie = leave.headers().firstValue("Set-Cookie").orElse("").split(";")[0];
    String back = provider.resolved(testCase.path("back").asText(BACK));
    var come = send(address, "GET", "/sign-in/callback?" + back, "Cookie", cookie);
    answer.put("back", come.statusCode() + " " + come.headers().firstValue("Location").orElse(""));
    String session = come.headers().firstValue("Set-Cookie").orElse("").split(";")[0];
    if (come.statusCode() != 303) return;
    answer.put("expenses", send(address, "GET", "/expenses", "Cookie", session).statusCode());
    var out = send(address, "POST", "/sign-out", "Cookie", session, "Origin", address.toString());
    answer.put("signOut", out.statusCode() + " " + placeheld(out.headers().firstValue("Location").orElse(""), provider));
  }

  /**
   * What the door for agents answers to a program that brings the access token of the case: its status, its
   * challenge, and the tools it offers or the words of its refusal.
   */
  private static String agentAnswerOf(SignInProvider provider, URI address, JsonNode testCase) throws Exception {
    String authorization = testCase.path("authorization").asText("Bearer {token}").replace("{token}", provider.accessToken());
    String list = "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"tools/list\",\"params\":{\"_meta\":{"
        + "\"io.modelcontextprotocol/protocolVersion\":\"2026-07-28\",\"io.modelcontextprotocol/clientCapabilities\":{}}}}";
    var request = HttpRequest.newBuilder(address.resolve(testCase.path("door").asText("/mcp")))
        .POST(BodyPublishers.ofString(list)).header("Content-Type", "application/json")
        .header("MCP-Protocol-Version", "2026-07-28").header("Mcp-Method", "tools/list");
    if (!authorization.isEmpty()) request.header("Authorization", authorization);
    var answer = BROWSER.send(request.build(), BodyHandlers.ofString());
    JsonNode body = JSON.readTree(answer.body());
    String said = body.has("result") ? StreamSupport.stream(body.path("result").path("tools").spliterator(), false)
        .map(tool -> tool.path("name").asText()).collect(Collectors.joining(",")) : body.path("detail").asText();
    return answer.statusCode() + " " + placeheld(answer.headers().firstValue("WWW-Authenticate").orElse("-"), provider)
        + " " + said;
  }

  /**
   * What a resource or the page answers to a program that brings the access token of the case, beside a cookie where the
   * case has one: the status, the challenge, and the name of who asks or the words of the refusal.
   */
  private static String callAnswerOf(SignInProvider provider, URI address, JsonNode testCase) throws Exception {
    String[] call = testCase.path("call").asText().split(" ", 2);
    String authorization = testCase.path("authorization").asText("Bearer {token}").replace("{token}", provider.accessToken());
    var request = HttpRequest.newBuilder(address.resolve(call[1])).header("Content-Type", "application/json")
        .method(call[0], call[0].equals("GET") ? BodyPublishers.noBody() : BodyPublishers.ofString(testCase.path("body").toString()));
    if (!authorization.isEmpty()) request.header("Authorization", authorization);
    if (testCase.has("cookie")) request.header("Cookie", testCase.path("cookie").asText());
    var answer = BROWSER.send(request.build(), BodyHandlers.ofString());
    JsonNode body = JSON.readTree(answer.body());
    return answer.statusCode() + " " + placeheld(answer.headers().firstValue("WWW-Authenticate").orElse("-"), provider) + " "
        + body.path("name").asText(body.path("detail").asText());
  }

  private static HttpResponse<String> send(URI address, String method, String path, String... headers) throws Exception {
    var request = HttpRequest.newBuilder(address.resolve(path)).method(method, BodyPublishers.noBody());
    if (headers.length > 0) request.headers(headers);
    return BROWSER.send(request.build(), BodyHandlers.ofString());
  }

  /** The lines that name a failed sign-in, which name the failure by the class of Java that found it. */
  private static String failureOf(String log) {
    return log.lines().filter(line -> line.contains(FAILED)).map(line -> line.substring(line.indexOf(FAILED)))
        .collect(Collectors.joining("\n"));
  }

  /** A text with the addresses and the random values of this run replaced by their placeholders. */
  private static String placeheld(String text, SignInProvider provider) {
    String held = text.replace(provider.issuer, "{issuer}").replace(provider.application, "{application}");
    for (String random : new String[] {provider.state, provider.nonce, provider.challenge}) {
      if (random != null) held = held.replace(random, "{random}");
    }
    return held.replace(String.valueOf(URI.create(provider.application).getPort()), "{port}");
  }

  /**
   * Below the range from which the system hands out a port to whoever asks for any, so that no other program of the
   * run takes it between this check and the start of the application, and never twice to cases that run at once.
   */
  private static final java.util.concurrent.atomic.AtomicInteger NEXT_PORT =
      new java.util.concurrent.atomic.AtomicInteger(20_000 + (int) (ProcessHandle.current().pid() % 1_000) * 10);

  private static int freePort() throws IOException {
    while (true) {
      int port = NEXT_PORT.getAndIncrement();
      try (ServerSocket free = new ServerSocket(port)) {
        return free.getLocalPort();
      } catch (IOException taken) {
        // Another program holds it; the next one may be free.
      }
    }
  }
}
