package cloud.debraighter.hexagon.examples;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

/**
 * A Chrome that a test uses as a person does: it finds things by role and name, clicks and types. It
 * speaks the protocol of the developer tools, so no library is needed. The variable CHROME holds the
 * path of the program, and the tests that need it do not run without it.
 */
final class Browser implements AutoCloseable {
  static final String PROGRAM = "CHROME";
  private static final ObjectMapper JSON = new ObjectMapper();
  private static final long PATIENCE = 20;
  /** The first start on a machine reads the whole program from the disk. */
  private static final long PATIENCE_AT_START = 90;

  private final Process process;
  private final Path profile;
  private final HttpClient client = HttpClient.newHttpClient();
  private final WebSocket socket;
  private final AtomicInteger count = new AtomicInteger();
  private final Map<Integer, CompletableFuture<JsonNode>> answers = new ConcurrentHashMap<>();

  Browser() throws IOException {
    profile = Files.createTempDirectory("chrome");
    // It opens nothing but the application of the test, and a container has no room for its sandbox.
    process = new ProcessBuilder(System.getenv(PROGRAM), "--headless=new", "--no-sandbox", "--remote-debugging-port=0",
        "--user-data-dir=" + profile, "--no-first-run", "--no-proxy-server", "about:blank")
        .redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
    Path port = profile.resolve("DevToolsActivePort");
    List<String> lines = until(() -> {
      try {
        List<String> read = Files.exists(port) ? Files.readAllLines(port) : List.of();
        return read.size() < 2 ? null : read;
      } catch (IOException e) {
        return null;
      }
    }, PATIENCE_AT_START, "Chrome does not start");
    socket = client.newWebSocketBuilder()
        .buildAsync(URI.create("ws://127.0.0.1:" + lines.get(0) + lines.get(1)), new Listener()).join();
  }

  private final class Listener implements WebSocket.Listener {
    private final StringBuilder message = new StringBuilder();

    @Override
    public CompletionStage<?> onText(WebSocket from, CharSequence data, boolean last) {
      message.append(data);
      if (last) {
        try {
          JsonNode answer = JSON.readTree(message.toString());
          CompletableFuture<JsonNode> waiting = answer.has("id") ? answers.remove(answer.get("id").asInt()) : null;
          if (waiting != null) waiting.complete(answer);
        } catch (IOException e) {
          throw new IllegalStateException(e);
        }
        message.setLength(0);
      }
      from.request(1);
      return null;
    }
  }

  private synchronized CompletableFuture<JsonNode> sent(String session, String method, ObjectNode parameters) {
    int id = count.incrementAndGet();
    CompletableFuture<JsonNode> answer = new CompletableFuture<>();
    answers.put(id, answer);
    ObjectNode message = JSON.createObjectNode().put("id", id).put("method", method);
    if (session != null) message.put("sessionId", session);
    message.set("params", parameters);
    socket.sendText(message.toString(), true).join();
    return answer;
  }

  private JsonNode call(String session, String method, Object... parameters) {
    ObjectNode named = JSON.createObjectNode();
    for (int i = 0; i < parameters.length; i += 2) named.set((String) parameters[i], JSON.valueToTree(parameters[i + 1]));
    JsonNode answer = sent(session, method, named).orTimeout(20, TimeUnit.SECONDS).join();
    if (answer.has("error")) throw new IllegalStateException(method + ": " + answer.get("error"));
    return answer.get("result");
  }

  /** Asks again and again until there is an answer. */
  static <T> T until(Supplier<T> asked, String otherwise) {
    return until(asked, PATIENCE, otherwise);
  }

  private static <T> T until(Supplier<T> asked, long seconds, String otherwise) {
    long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(seconds);
    while (true) {
      T answer = asked.get();
      if (answer != null) return answer;
      if (System.nanoTime() > end) throw new AssertionError(otherwise);
      try {
        Thread.sleep(15);
      } catch (InterruptedException e) {
        throw new IllegalStateException(e);
      }
    }
  }

  /** Cookies of one person do not reach another one. */
  final class Person {
    private final String context = call(null, "Target.createBrowserContext").get("browserContextId").asText();

    Tab open(String address) {
      String target = call(null, "Target.createTarget", "url", "about:blank", "browserContextId", context).get("targetId").asText();
      Tab tab = new Tab(target);
      call(tab.session, "Emulation.setFocusEmulationEnabled", "enabled", true); // several tabs are in use at once
      call(tab.session, "Accessibility.enable");
      tab.go(address);
      return tab;
    }

    void leave() {
      call(null, "Target.disposeBrowserContext", "browserContextId", context);
    }
  }

  final class Tab {
    private final String target;
    private final String session;

    private Tab(String target) {
      this.target = target;
      session = call(null, "Target.attachToTarget", "targetId", target, "flatten", true).get("sessionId").asText();
    }

    void close() {
      call(null, "Target.closeTarget", "targetId", target);
    }

    void go(String address) {
      call(session, "Page.navigate", "url", address);
    }

    /** The value of an expression, or null while the page is changing. */
    JsonNode value(String expression) {
      JsonNode answer = sent(session, "Runtime.evaluate", JSON.createObjectNode().put("expression", expression)
          .put("returnByValue", true).put("awaitPromise", true)).orTimeout(20, TimeUnit.SECONDS).join();
      JsonNode result = answer.path("result");
      return answer.has("error") || result.has("exceptionDetails") || result.path("result").path("subtype").asText().equals("null")
          ? null : result.path("result").get("value");
    }

    /** The only visible thing with this role and name inside a part of the page, or null. */
    Thing find(String part, String role, String name) {
      JsonNode root = call(session, "Runtime.evaluate", "expression", "document.querySelector(" + quoted(part) + ")").path("result");
      if (!root.has("objectId")) return null;
      ObjectNode asked = JSON.createObjectNode().put("objectId", root.get("objectId").asText()).put("role", role).put("accessibleName", name);
      JsonNode found = sent(session, "Accessibility.queryAXTree", asked).orTimeout(20, TimeUnit.SECONDS).join().path("result").path("nodes");
      Thing thing = null;
      for (JsonNode node : found) {
        if (node.path("ignored").asBoolean()) continue;
        if (thing != null) throw new AssertionError("There are several: " + role + " '" + name + "'");
        thing = new Thing(node.get("backendDOMNodeId").asInt());
      }
      return thing;
    }

    final class Thing {
      private final int node;

      private Thing(int node) {
        this.node = node;
      }

      /** Calls a function of JavaScript with this element. */
      JsonNode with(String function, Object... arguments) {
        String object = call(session, "DOM.resolveNode", "backendNodeId", node).path("object").get("objectId").asText();
        return call(session, "Runtime.callFunctionOn", "objectId", object, "functionDeclaration", function, "returnByValue", true,
            "arguments", Arrays.stream(arguments).map(one -> Collections.singletonMap("value", one)).toList())
            .path("result").get("value");
      }

      /** With the mouse, so what lies under something else is not reached. */
      void click() {
        call(session, "DOM.scrollIntoViewIfNeeded", "backendNodeId", node);
        JsonNode corners = call(session, "DOM.getContentQuads", "backendNodeId", node).path("quads").get(0);
        double x = (corners.get(0).asDouble() + corners.get(4).asDouble()) / 2;
        double y = (corners.get(1).asDouble() + corners.get(5).asDouble()) / 2;
        for (String type : List.of("mousePressed", "mouseReleased")) {
          call(session, "Input.dispatchMouseEvent", "type", type, "x", x, "y", y, "button", "left", "clickCount", 1);
        }
      }

      /** Replaces what stands in the field. */
      void type(String text) {
        with("function () { this.focus(); this.select(); }");
        if (text.isEmpty()) {
          for (String type : List.of("keyDown", "keyUp")) {
            call(session, "Input.dispatchKeyEvent", "type", type, "key", "Delete", "code", "Delete", "windowsVirtualKeyCode", 46);
          }
        } else {
          call(session, "Input.insertText", "text", text);
        }
      }
    }
  }

  static String quoted(String text) {
    return JSON.getNodeFactory().textNode(text).toString();
  }

  @Override
  public void close() throws IOException {
    try {
      call(null, "Browser.close");
      process.waitFor(5, TimeUnit.SECONDS);
    } catch (InterruptedException | RuntimeException e) {
      // It ends below in any case.
    }
    process.destroyForcibly().onExit().join();
    client.shutdownNow();
    try (var files = Files.walk(profile)) {
      files.sorted(Comparator.reverseOrder()).forEach(file -> file.toFile().delete());
    }
  }
}
