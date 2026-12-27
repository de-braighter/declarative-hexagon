package cloud.debraighter.hexagon.examples;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cloud.debraighter.hexagon.start.Run;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The life of a packaged application, as docs/running.md says and as run.test.ts asks the Node.js build. */
class RunTest {
  private static final String CONTRACT = """
      openapi: 3.1.0
      info: { title: Notes, version: 1.0.0 }
      paths:
        /notes:
          get: { responses: { "200": { description: ok, content: { application/json: { schema: { type: array, items: { $ref: '#/components/schemas/Note' } } } } } } }
          post:
            requestBody: { required: true, content: { application/json: { schema: { $ref: '#/components/schemas/Note' } } } }
            responses: { "201": { description: ok, content: { application/json: { schema: { $ref: '#/components/schemas/Note' } } } } }
      components: { schemas: { Note: { type: object, required: [id, text], properties: { id: { type: string, readOnly: true }, text: { type: string } } } } }
      """;
  private static final String BODY = "{\"text\":\"milk\"}";
  /** Long enough for a call to be handed on, and for a signal to arrive. */
  private static final long ARRIVAL_MILLISECONDS = 500;
  private static final long SECONDS_TO_END = 30;

  @TempDir
  Path folder;
  private final HttpClient client = HttpClient.newHttpClient();
  private final Map<String, String> environment = new HashMap<>(Map.of("PORT", "0"));
  private final StringBuffer log = new StringBuffer();
  private Process process;

  @BeforeEach
  void pack() throws IOException {
    write("package.yaml", "name: notes\nversion: 1.0.0\nhexagon: \"0.1\"\n");
    write("weave.yaml", "openapi: openapi.yaml\nresources:\n  /notes: {}\n");
    write("openapi.yaml", CONTRACT);
  }

  @AfterEach
  void end() {
    if (process != null) process.destroyForcibly();
  }

  private void write(String name, String content) throws IOException {
    Path file = folder.resolve(name);
    Files.createDirectories(file.getParent());
    Files.writeString(file, content);
  }

  /** Starts the package and answers its address, or null if it has ended instead. */
  private URI start() throws IOException {
    ProcessBuilder builder = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java").toString(),
        "-cp", System.getProperty("java.class.path"), Run.class.getName(), folder.toString());
    builder.environment().keySet().removeIf(name -> name.startsWith("DATABASE_") || name.startsWith("SIGN_IN_") || name.contains("JAVA"));
    builder.environment().putAll(environment);
    process = builder.start();
    Thread.ofVirtual().start(() -> process.errorReader().lines().forEach(line -> log.append(line).append('\n')));
    String line = process.inputReader().readLine();
    return line == null ? null : URI.create(line.substring("listening ".length()));
  }

  private int exitCode() throws InterruptedException {
    assertTrue(process.waitFor(SECONDS_TO_END, TimeUnit.SECONDS), "still runs: " + log);
    return process.exitValue();
  }

  /** The exit code of a package that does not start. */
  private int refused() throws IOException, InterruptedException {
    assertNull(start());
    return exitCode();
  }

  private int status(URI address) throws IOException, InterruptedException {
    return client.send(HttpRequest.newBuilder(address).build(), HttpResponse.BodyHandlers.discarding()).statusCode();
  }

  private static int freePort() throws IOException {
    try (ServerSocket socket = new ServerSocket(0)) {
      return socket.getLocalPort();
    }
  }

  /** @param answer what the server says from now on */
  private record Begun(Socket socket, BufferedReader answer) implements AutoCloseable {
    @Override
    public void close() throws IOException {
      socket.close();
    }
  }

  /** A create whose body has not arrived in whole, so that the call is under way for as long as the test likes. */
  private static Begun begun(URI address) throws IOException, InterruptedException {
    Socket socket = new Socket("127.0.0.1", address.getPort());
    write(socket, "POST /notes HTTP/1.1\r\nHost: localhost\r\nContent-Type: application/json\r\nContent-Length: "
        + BODY.length() + "\r\nExpect: 100-continue\r\n\r\n" + BODY.substring(0, 1));
    // The server says this right before it hands the call on, however busy the machine is.
    BufferedReader answer = reader(socket);
    assertEquals("HTTP/1.1 100 Continue", answer.readLine());
    while (!answer.readLine().isEmpty()) continue;
    Thread.sleep(ARRIVAL_MILLISECONDS);
    return new Begun(socket, answer);
  }

  private static void write(Socket socket, String text) throws IOException {
    socket.getOutputStream().write(text.getBytes(StandardCharsets.UTF_8));
    socket.getOutputStream().flush();
  }

  private static BufferedReader reader(Socket socket) throws IOException {
    return new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
  }

  @Test
  void endsACallUnderWayBeforeItStops() throws Exception {
    int healthPort = freePort();
    environment.put("HEALTH_PORT", String.valueOf(healthPort));
    URI address = start();
    URI health = URI.create("http://127.0.0.1:" + healthPort);
    assertEquals(200, status(health.resolve("/livez")));
    assertEquals(200, status(health.resolve("/readyz")));
    assertEquals(404, status(health.resolve("/notes")));
    try (Begun call = begun(address)) {
      process.destroy();
      Thread.sleep(ARRIVAL_MILLISECONDS);
      assertEquals(200, status(health.resolve("/livez")));
      assertEquals(503, status(health.resolve("/readyz")));
      write(call.socket(), BODY.substring(1));
      assertEquals("HTTP/1.1 201 Created", call.answer().readLine());
    }
    assertEquals(0, exitCode());
  }

  @Test
  void stopsAtOnceWhenNobodyWaits() throws Exception {
    URI address = start();
    assertEquals(200, status(address.resolve("/notes")));
    long begin = System.nanoTime();
    process.destroy();
    assertEquals(0, exitCode());
    assertTrue(TimeUnit.NANOSECONDS.toSeconds(System.nanoTime() - begin) < 10, "waited for nobody");
  }

  @Test
  void cutsACallOffAtTheEndOfItsTime() throws Exception {
    environment.put("STOP_SECONDS", "0");
    try (Begun call = begun(start())) {
      process.destroy();
      assertEquals(3, exitCode());
    }
  }

  @Test
  void answersToItsPublicAddressOnly() throws Exception {
    environment.putAll(Map.of("LISTEN", "all", "PUBLIC_ADDRESS", "https://notes.example", "DATABASE_URL", "memory"));
    URI address = start();
    assertEquals("200", answerTo(address, "notes.example"));
    assertEquals("421", answerTo(address, "localhost"));
  }

  private static String answerTo(URI address, String host) throws IOException {
    try (Socket socket = new Socket("127.0.0.1", address.getPort())) {
      write(socket, "GET /notes HTTP/1.1\r\nHost: " + host + "\r\n\r\n");
      return reader(socket).readLine().split(" ")[1];
    }
  }

  @Test
  void takesARequestOfTheSizeThatTheEnvironmentSays() throws Exception {
    // More than Jackson reads as one text by default.
    String largest = "{\"text\":\"" + "x".repeat(25_000_000) + "\"}";
    environment.put("MAX_REQUEST_BYTES", String.valueOf(largest.length()));
    URI notes = start().resolve("/notes");
    HttpResponse<String> created = create(notes, largest);
    assertEquals(201, created.statusCode(), () -> created.body() + log);
    assertTrue(created.body().length() > largest.length());
    assertEquals(413, create(notes, largest + " ").statusCode());
  }

  private HttpResponse<String> create(URI notes, String body) throws IOException, InterruptedException {
    return client.send(HttpRequest.newBuilder(notes).header("Content-Type", "application/json")
        .POST(HttpRequest.BodyPublishers.ofString(body)).build(), HttpResponse.BodyHandlers.ofString());
  }

  @Test
  void drawsThePageOfThePackage() throws Exception {
    write("page/index.html", "<!doctype html><title>Mine</title>");
    URI address = start();
    HttpResponse<String> page = client.send(HttpRequest.newBuilder(address.resolve("/ui/")).build(), HttpResponse.BodyHandlers.ofString());
    assertTrue(page.body().contains("Mine"), page.body());
  }

  @Test
  void refusesAWrongEnvironmentWithEveryReason() throws Exception {
    environment.putAll(Map.of("PORT", "http", "LISTEN", "all"));
    assertEquals(2, refused());
    awaitLog("PORT must be");
    awaitLog("LISTEN=all needs PUBLIC_ADDRESS");
    awaitLog("LISTEN=all needs DATABASE_URL");
  }

  @Test
  void refusesHooksThatItCannotRun() throws Exception {
    write("hooks.js", "export const hooks = {};");
    assertEquals(2, refused());
    awaitLog("hooks.js holds hooks for Node.js");
  }

  @Test
  void refusesAWeaveFileWithAMistake() throws Exception {
    write("weave.yaml", "openapi: openapi.yaml\nresources:\n  /notes: { hooks: { usecase.beforeCreate: wait } }\n");
    assertEquals(2, refused());
    awaitLog("wait");
  }

  @Test
  void refusesAPartOutsideOfThePackage(@TempDir Path elsewhere) throws Exception {
    for (String name : List.of("weave.yaml", "openapi.yaml")) Files.copy(folder.resolve(name), elsewhere.resolve(name));
    write("weave.yaml", "parts:\n  notes: { use: " + folder.toRealPath().relativize(elsewhere.toRealPath()) + "/weave.yaml }\n");
    assertEquals(2, refused());
    awaitLog("part notes lies outside of the package");
  }

  @Test
  void saysThatAnotherTryMayHelpWithoutItsDatabase() throws Exception {
    environment.put("DATABASE_URL", "jdbc:postgresql://127.0.0.1:1/none");
    assertEquals(1, refused());
  }

  @Test
  void writesEveryEventAsOneLineOfJson() throws Exception {
    environment.putAll(Map.of("LOG_FORMAT", "json", "DATABASE_PORT", "1"));
    start();
    process.destroy();
    assertEquals(0, exitCode());
    awaitLog("lives in memory");
    List<String> messages = new ArrayList<>();
    for (String line : log.toString().strip().split("\n")) {
      JsonNode event = new ObjectMapper().readTree(line);
      assertEquals("info", event.path("level").asText());
      messages.add(event.path("message").asText());
    }
    assertEquals(List.of("DATABASE_PORT is no variable of an application, so it is not read",
        "The data lives in memory and is gone when the application ends"), messages);
  }

  /** The end of the log may arrive a moment after the end of the process. */
  private void awaitLog(String part) throws InterruptedException {
    for (int i = 0; i < 50 && log.indexOf(part) < 0; i++) Thread.sleep(20);
    assertTrue(log.indexOf(part) >= 0, log.toString());
  }
}
