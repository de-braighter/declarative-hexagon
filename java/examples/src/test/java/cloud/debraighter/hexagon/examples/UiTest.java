package cloud.debraighter.hexagon.examples;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cloud.debraighter.hexagon.Aspect;
import cloud.debraighter.hexagon.Registry;
import cloud.debraighter.hexagon.Weaver;
import cloud.debraighter.hexagon.approval.ApprovalDelegate;
import cloud.debraighter.hexagon.crud.CrudDelegate;
import cloud.debraighter.hexagon.rest.RestDelegate;
import cloud.debraighter.hexagon.shop.Shop;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** What the page of an application is made of. How it behaves in a browser is not tested here. */
class UiTest {
  private static final Path SHOP = Path.of("../../example/shop");

  @TempDir Path directory;

  /** The shop with a ui.yaml. */
  private Path shop(String ui) throws Exception {
    for (String name : List.of("openapi.yaml", "rules.yaml")) Files.copy(SHOP.resolve(name), directory.resolve(name));
    Files.writeString(directory.resolve("ui.yaml"), ui);
    return Files.writeString(directory.resolve("weave.yaml"), "ui: ui.yaml\n" + Files.readString(SHOP.resolve("weave.yaml")));
  }

  private static JsonNode view(Path weave) throws Exception {
    return new ObjectMapper().readTree(Weaver.application(weave, Shop.registry("view")).files().get("/ui/app.json").content());
  }

  private static JsonNode named(JsonNode list, String key, String name) {
    for (JsonNode one : list) if (one.path(key).asText().equals(name)) return one;
    throw new AssertionError(name + " is missing in " + list);
  }

  @Test
  void withoutAFileEverythingComesFromTheContract() throws Exception {
    JsonNode view = view(SHOP.resolve("weave.yaml"));
    assertEquals("Shop", view.path("title").asText());
    assertEquals(5, view.path("pages").size());
    JsonNode claims = named(view.path("pages"), "path", "/claims");
    assertEquals("Claims", claims.path("title").asText());
    assertEquals("[\"list\",\"create\",\"read\"]", claims.path("operations").toString());
    assertEquals("[\"text\",\"status\",\"note\"]", claims.path("list").toString());
    JsonNode decline = named(claims.path("actions"), "name", "decline");
    assertEquals("[\"open\"]", decline.path("from").toString());
    assertTrue(named(decline.path("fields"), "name", "reason").path("required").asBoolean());
    assertFalse(named(claims.path("actions"), "name", "reopen").has("fields"));
    assertEquals(20, named(view.path("pages"), "path", "/customers").path("limit").asInt());
  }

  @Test
  void thePageKnowsWhetherAChangeNeedsTheLatestState() throws Exception {
    JsonNode tasks = view(Path.of("../../example/tasks/weave.yaml")).path("pages").path(0);
    assertEquals("true", tasks.path("versioned").toString());
    assertEquals("false", view(SHOP.resolve("weave.yaml")).path("pages").path(0).path("versioned").toString());
  }

  @Test
  void theFileSaysOnlyWhatIsDifferent() throws Exception {
    JsonNode view = view(shop("""
        title: Corner shop
        pages:
          /contracts:
            list: [months, title]
            fields:
              title: { label: Subject, from: /customers }
          /claims:
            actions:
              decline: { label: Turn down, fields: { reason: { label: Why } } }
        """));
    assertEquals("Corner shop", view.path("title").asText());
    // What is not named follows after what is.
    assertEquals(List.of("/contracts", "/claims", "/articles", "/currencies", "/customers"), view.path("pages").findValuesAsText("path"));
    assertEquals("[\"months\",\"title\"]", view.at("/pages/0/list").toString());
    JsonNode subject = named(view.at("/pages/0/fields"), "name", "title");
    assertEquals("Subject", subject.path("label").asText());
    assertEquals("name", subject.path("show").asText(), "the first text of a customer");
    assertEquals("Turn down", named(view.at("/pages/1/actions"), "name", "decline").path("label").asText());
    assertEquals("Why", named(view.at("/pages/1/actions"), "name", "decline").at("/fields/0/label").asText());
  }

  /** The names of the shop's table, column, hooks and rule. */
  @ParameterizedTest
  @CsvSource({"product_name", "product", "priceLimit", "limitDuration", "fixedCurrencies", "usecase"})
  void nothingOfTheInsideReachesTheBrowser(String secret) throws Exception {
    for (var file : Weaver.application(SHOP.resolve("weave.yaml"), Shop.registry("inside")).files().entrySet()) {
      assertFalse(new String(file.getValue().content(), StandardCharsets.UTF_8).contains(secret), file.getKey());
    }
  }

  @Test
  void everyMistakeIsReportedOnceWithItsPlace() throws Exception {
    Path weave = shop("""
        pages:
          /invoices: {}
          /claims:
            list: [text, state]
            colour: red
            fields:
              txt: { label: Text }
              text: { from: /suppliers }
              note: { from: /customers, show: fullName }
              status: { show: name }
            actions:
              cancel: { label: Withdraw }
              reopen: { fields: { note: { label: Note } } }
              decline: { fields: { note: { label: Note } } }
          /articles:
            fields:
              available: { from: /customers }
        """);
    List<String> expected = List.of(
        "ui: pages: the contract has no resource /invoices",
        "ui: /claims: list: the contract has no property 'state'",
        "$.pages./claims: property 'colour'",
        "ui: /claims: fields: the contract has no property 'txt'",
        "ui: /claims: fields: text: from: the contract has no resource /suppliers",
        "ui: /claims: fields: note: show: /customers has no property 'fullName'",
        "$.pages./claims.fields.status",
        "ui: /claims: actions: the contract has no action 'cancel'",
        "ui: /claims: actions: reopen: fields: the contract has no input 'note'",
        "ui: /claims: actions: decline: fields: the contract has no property 'note'",
        "ui: /articles: fields: available: from: an id is a text, this property is not");
    var error = assertThrows(IllegalArgumentException.class, () -> Weaver.check(weave, Shop.registry("mistakes")));
    List<String> missing = new ArrayList<>(expected);
    missing.removeIf(error.getMessage()::contains);
    assertEquals(List.of(), missing, error::getMessage);
    assertEquals(expected.size(), error.getMessage().lines().filter(line -> line.startsWith("- ")).count(), error::getMessage);
  }

  @Test
  void aFileThatNobodyReadsIsReported() throws Exception {
    Path weave = shop("title: Shop");
    Aspect[] withoutPages = {RestDelegate.aspect(), CrudDelegate.aspect(), ApprovalDelegate.aspect()};
    var error = assertThrows(IllegalArgumentException.class, () -> Weaver.check(weave, new Registry(withoutPages)));
    assertTrue(error.getMessage().contains("ui needs pages in the registry"), error::getMessage);
  }

  @ParameterizedTest
  @CsvSource(nullValues = "none", value = {"none, 'ui: the file cannot be read'", "'title: [', 'ui: the file cannot be read as YAML'", "'title: A\ntitle: B', 'ui: the file cannot be read as YAML'"})
  void aFileThatCannotBeReadIsReported(String ui, String message) throws Exception {
    Path weave = shop(ui == null ? "" : ui.replace("\\n", "\n"));
    if (ui == null) Files.delete(directory.resolve("ui.yaml"));
    var error = assertThrows(IllegalArgumentException.class, () -> Weaver.check(weave, Shop.registry("unreadable")));
    assertTrue(error.getMessage().contains(message), error::getMessage);
  }

  @Test
  void thePageAndAllItNamesAreServed() throws Exception {
    try (var server = Shop.start(0, SHOP.resolve("weave.yaml"), "served")) {
      check(server.uri());
    }
  }

  static void check(URI application) throws Exception {
    var client = HttpClient.newBuilder().proxy(HttpClient.Builder.NO_PROXY).followRedirects(HttpClient.Redirect.NORMAL).build();
    var page = client.send(HttpRequest.newBuilder(application.resolve("/ui")).build(), BodyHandlers.ofString());
    assertEquals(200, page.statusCode());
    assertEquals("/ui/", page.uri().getPath());
    assertTrue(page.headers().firstValue("Content-Security-Policy").isPresent());
    for (String name : List.of("ui.css", "ui.js", "fields.js", "app.json", "person.json")) {
      var file = client.send(HttpRequest.newBuilder(page.uri().resolve(name)).build(), BodyHandlers.ofString());
      assertEquals(200, file.statusCode(), name);
      assertFalse(file.body().isBlank(), name);
    }
  }
}
