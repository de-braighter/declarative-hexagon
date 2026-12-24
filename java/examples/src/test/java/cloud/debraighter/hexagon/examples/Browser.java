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
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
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
  private final Map<String, Set<String>> requests = new ConcurrentHashMap<>();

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
          else count(answer);
        } catch (IOException e) {
          throw new IllegalStateException(e);
        }
        message.setLength(0);
      }
      from.request(1);
      return null;
    }
  }

  /** The requests of every tab that are on their way. The events come in the order in which things happen. */
  private void count(JsonNode event) {
    Set<String> open = requests.computeIfAbsent(event.path("sessionId").asText(), session -> ConcurrentHashMap.newKeySet());
    String request = event.path("params").path("requestId").asText();
    switch (event.path("method").asText()) {
      case "Network.requestWillBeSent" -> open.add(request);
      case "Network.loadingFinished", "Network.loadingFailed" -> open.remove(request);
      default -> { }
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
      call(tab.session, "Network.enable");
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

    /** Runs a script before those of every page that this tab opens from now on. */
    void before(String script) {
      call(session, "Page.enable");
      call(session, "Page.addScriptToEvaluateOnNewDocument", "source", script);
    }

    /** The value of an expression, or null while the page is changing. */
    JsonNode value(String expression) {
      JsonNode answer = sent(session, "Runtime.evaluate", JSON.createObjectNode().put("expression", expression)
          .put("returnByValue", true).put("awaitPromise", true)).orTimeout(20, TimeUnit.SECONDS).join();
      JsonNode result = answer.path("result");
      return answer.has("error") || result.has("exceptionDetails") || result.path("result").path("subtype").asText().equals("null")
          ? null : result.path("result").get("value");
    }

    /** Waits until the page has asked for all it needs and has had time to show it. */
    void settle() {
      Set<String> open = requests.computeIfAbsent(session, key -> ConcurrentHashMap.newKeySet());
      until(() -> {
        for (int i = 0; i < 3; i++) {
          if (value("new Promise(done => setTimeout(() => done(true), 5))") == null || !open.isEmpty()) return null;
        }
        return true;
      }, "the page does not come to rest");
    }

    /** The whole page. */
    Thing page() {
      return new Thing(call(session, "DOM.getDocument", "depth", 0).path("root").get("backendNodeId").asInt(), null);
    }

    /** One key, where the page has the focus. */
    void press(String key, int code) {
      press(key, code, false);
    }

    void press(String key, int code, boolean shift) {
      ObjectNode sent = JSON.createObjectNode().put("key", key).put("code", key).put("windowsVirtualKeyCode", code).put("modifiers", shift ? 8 : 0);
      if (key.equals("Enter")) sent.put("text", "\r");
      for (String type : List.of("keyDown", "keyUp")) {
        JsonNode answer = sent(session, "Input.dispatchKeyEvent", sent.deepCopy().put("type", type)).orTimeout(20, TimeUnit.SECONDS).join();
        if (answer.has("error")) throw new AssertionError(answer.toString());
      }
    }

    /** Writes where the page has the focus. */
    void write(String text) {
      call(session, "Input.insertText", "text", text);
    }

    /** A thing as somebody finds it who does not see the page: by its role and its name. */
    final class Thing {
      private final int node;
      private final JsonNode heard;

      private Thing(int node, JsonNode heard) {
        this.node = node;
        this.heard = heard;
      }

      /** Everything of these roles inside, in the order of the page. */
      List<Thing> all(String... roles) {
        ObjectNode asked = JSON.createObjectNode().put("backendNodeId", node);
        JsonNode nodes = sent(session, "Accessibility.queryAXTree", asked).orTimeout(20, TimeUnit.SECONDS).join().path("result").path("nodes");
        List<Thing> things = new ArrayList<>();
        for (JsonNode one : nodes) {
          if (!one.path("ignored").asBoolean() && Arrays.asList(roles).contains(one.path("role").path("value").asText())) {
            things.add(new Thing(one.get("backendDOMNodeId").asInt(), one));
          }
        }
        return things;
      }

      /** The only thing with this name and one of these roles inside, or null. */
      Thing find(String name, String... roles) {
        List<Thing> found = all(roles).stream().filter(one -> one.name().equals(name)).toList();
        if (found.size() > 1) throw new AssertionError("There are several: " + String.join(" or ", roles) + " '" + name + "'");
        return found.isEmpty() ? null : found.getFirst();
      }

      String role() {
        return heard.path("role").path("value").asText();
      }

      String name() {
        return heard.path("name").path("value").asText();
      }

      String description() {
        return heard.path("description").path("value").asText();
      }

      boolean is(String property) {
        for (JsonNode one : heard.path("properties")) {
          if (one.path("name").asText().equals(property)) return one.path("value").path("value").asText().equals("true");
        }
        return false;
      }

      /** What is read out for it. */
      String text() {
        StringBuilder text = new StringBuilder();
        all("StaticText").forEach(one -> text.append(one.name()));
        return text.toString();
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
