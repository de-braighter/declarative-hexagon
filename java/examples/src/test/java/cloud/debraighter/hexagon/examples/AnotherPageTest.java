package cloud.debraighter.hexagon.examples;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cloud.debraighter.hexagon.Weaver;
import cloud.debraighter.hexagon.library.Library;
import cloud.debraighter.hexagon.messages.InMemoryBroker;
import cloud.debraighter.hexagon.rest.Server;
import cloud.debraighter.hexagon.shop.Shop;
import cloud.debraighter.hexagon.start.InventedPersons;
import cloud.debraighter.hexagon.start.Start;
import cloud.debraighter.hexagon.ui.UiPages;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.networknt.schema.JsonSchemaFactory;
import com.networknt.schema.SpecVersion.VersionFlag;
import java.io.IOException;
import java.net.CookieManager;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Somebody else's page draws the application. Whether it draws it well is a matter of PageScenariosTest. */
class AnotherPageTest {
  private static final Path EXAMPLES = Path.of("../../example");
  private static final ObjectMapper JSON = new ObjectMapper();
  private static final JsonNode SCHEMA = schema();

  @TempDir Path directory;

  private static JsonNode schema() {
    try {
      return JSON.readTree(Path.of("../../schema/view.schema.json").toFile());
    } catch (IOException e) {
      throw new IllegalStateException(e);
    }
  }

  private Path page() throws IOException {
    Path page = Files.createDirectories(directory.resolve("page"));
    Files.writeString(page.resolve("index.html"), "<!doctype html><title>Mine</title>");
    return page;
  }

  private static HttpResponse<String> get(URI server, String path) throws Exception {
    HttpClient client = HttpClient.newBuilder().proxy(HttpClient.Builder.NO_PROXY).build();
    return client.send(HttpRequest.newBuilder(server.resolve(path)).build(), BodyHandlers.ofString());
  }

  @Test
  void theFolderTakesThePlaceOfTheOwnPage() throws Exception {
    Path page = page();
    Files.writeString(Files.createDirectories(page.resolve("parts")).resolve("draw.js"), "export {};");
    Files.write(page.resolve("letters.woff2"), new byte[] {1, 2, 3});
    var aspect = UiPages.aspect(page);
    // What happens to the folder later does not reach the application.
    Files.writeString(page.resolve("parts/draw.js"), "changed");
    Files.writeString(page.resolve("later.js"), "later");
    try (Server server = Start.start(EXAMPLES.resolve("tasks/weave.yaml"), 0, "another-page", new InMemoryBroker(), null, List.of(aspect))) {
      assertTrue(get(server.uri(), "/ui/").body().contains("Mine"));
      var script = get(server.uri(), "/ui/parts/draw.js");
      assertEquals("export {};", script.body());
      assertEquals("text/javascript; charset=utf-8", script.headers().firstValue("Content-Type").orElseThrow());
      assertEquals("nosniff", script.headers().firstValue("X-Content-Type-Options").orElseThrow());
      assertEquals("font/woff2", get(server.uri(), "/ui/letters.woff2").headers().firstValue("Content-Type").orElseThrow());
      String policy = get(server.uri(), "/ui/").headers().firstValue("Content-Security-Policy").orElseThrow();
      assertTrue(policy.contains("default-src 'none'") && policy.contains("font-src 'self'"), policy);
      for (String gone : List.of("/ui/ui.js", "/ui/later.js", "/ui/index.html")) assertEquals(404, get(server.uri(), gone).statusCode(), gone);
      assertEquals("Tasks", JSON.readTree(get(server.uri(), "/ui/app.json").body()).get("title").asText());
      assertEquals(200, get(server.uri(), "/ui/person.json").statusCode());
    }
  }

  private void refused(String message, Path page) {
    var error = assertThrows(IllegalArgumentException.class, () -> UiPages.aspect(page));
    assertTrue(error.getMessage().contains(message), error.getMessage());
  }

  @ParameterizedTest
  @ValueSource(strings = {".env", "notes.docx", "Makefile", ".git/config.txt", "parts/.hidden.js", "app.json", "person.json"})
  void whatIsNoFileOfAPageIsNotShownToEverybody(String name) throws IOException {
    Path file = page().resolve(name);
    Files.createDirectories(file.getParent());
    Files.writeString(file, "secret");
    refused(name, directory.resolve("page"));
  }

  @Test
  void aLinkLeadsNowhere() throws IOException {
    Path page = page();
    Files.writeString(directory.resolve("secret.txt"), "secret");
    Path link = Files.createSymbolicLink(page.resolve("words.txt"), directory.resolve("secret.txt"));
    refused("words.txt is a link", page);
    Files.delete(link);
    Files.createSymbolicLink(page.resolve("parts"), Files.createDirectories(directory.resolve("elsewhere")));
    refused("parts is a link", page);
  }

  @Test
  void aFolderWithoutAPageIsReported() throws IOException {
    refused("has no index.html", Files.createDirectories(directory.resolve("empty")));
  }

  /** So whoever writes a page can rely on the schema. */
  @ParameterizedTest
  @ValueSource(strings = {"desk", "expenses", "invoices", "library", "orders", "renewal", "shop", "tasks", "versioned-renewal"})
  void theSchemaDescribesTheViewOfEveryExample(String example) throws Exception {
    try (var application = Weaver.application(EXAMPLES.resolve(example + "/weave.yaml"), part -> {
      String name = "view-" + example + part;
      var registry = part.isEmpty() ? Start.registry(name, new InMemoryBroker()) : Start.part(name, new InMemoryBroker());
      return Library.code(registry).with(Shop::register).signIn(part.isEmpty() ? new InventedPersons(Map.of()) : null);
    })) {
      fits(SCHEMA, application.files().get("/ui/app.json").content());
    }
  }

  @Test
  void theSchemaDescribesThePerson() throws Exception {
    JsonNode person = SCHEMA.get("$defs").get("person");
    var persons = new InventedPersons(Map.of("Sam", Set.of("STAFF")));
    try (Server server = Start.start(EXAMPLES.resolve("expenses/weave.yaml"), 0, "view-person", new InMemoryBroker(), persons)) {
      fits(person, get(server.uri(), "/ui/person.json").body().getBytes());
      HttpClient browser = HttpClient.newBuilder().proxy(HttpClient.Builder.NO_PROXY).cookieHandler(new CookieManager())
          .followRedirects(HttpClient.Redirect.NORMAL).build();
      browser.send(HttpRequest.newBuilder(server.uri().resolve(persons.start())).build(), BodyHandlers.discarding());
      browser.send(HttpRequest.newBuilder(server.uri().resolve("/sign-in?person=Sam&back=/ui/"))
          .header("Origin", server.uri().resolve("/").toString().replaceFirst("/$", ""))
          .POST(HttpRequest.BodyPublishers.noBody()).build(), BodyHandlers.discarding());
      byte[] sam = browser.send(HttpRequest.newBuilder(server.uri().resolve("/ui/person.json")).build(), BodyHandlers.ofByteArray()).body();
      assertEquals("Sam", JSON.readTree(sam).get("name").asText());
      fits(person, sam);
    }
  }

  private static void fits(JsonNode schema, byte[] content) throws IOException {
    var found = JsonSchemaFactory.getInstance(VersionFlag.V202012).getSchema(schema).validate(JSON.readTree(content));
    assertEquals(Set.of(), found);
  }
}
