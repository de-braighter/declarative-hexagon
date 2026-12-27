package cloud.debraighter.hexagon.examples;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cloud.debraighter.hexagon.shop.Shop;
import cloud.debraighter.hexagon.shop.ShopBindings;
import cloud.debraighter.hexagon.messages.InMemoryBroker;
import cloud.debraighter.hexagon.messages.MessageDelegate;
import cloud.debraighter.hexagon.library.Library;
import cloud.debraighter.hexagon.Page;
import cloud.debraighter.hexagon.Query;
import cloud.debraighter.hexagon.Registry;
import cloud.debraighter.hexagon.rest.Server;
import cloud.debraighter.hexagon.Weaver;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.DriverManager;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** Tests what was written by hand: the special cases and the weaving itself. */
class DifferencesTest {
  @TempDir Path directory;

  @ParameterizedTest
  @ValueSource(strings = {"usecase.beforeCreate", "usecase.beforeUpdate"})
  void shopRequiresTheDurationRuleBeforeGeneration(String point) throws Exception {
    Path file = weaveFile(point + ": limitDuration", "");
    var error = assertThrows(IllegalArgumentException.class, () -> ShopBindings.main(new String[] {file.toString()}));
    assertTrue(error.getMessage().contains("/contracts requires " + point + ": limitDuration"), error::getMessage);
  }

  @ParameterizedTest
  @ValueSource(strings = {"usecase.beforeCreate", "usecase.beforeUpdate"})
  void shopRequiresTheDurationRuleBeforeServing(String point) throws Exception {
    Path file = weaveFile(point + ": limitDuration", "");
    var error = assertThrows(IllegalArgumentException.class, () -> {
      try (Server ignored = Shop.start(0, file, "missingRule")) {}
    });
    assertTrue(error.getMessage().contains("/contracts"), error::getMessage);
    assertTrue(error.getMessage().contains(point), error::getMessage);
    assertTrue(error.getMessage().contains("limitDuration"), error::getMessage);
  }

  @Test
  void articlesUseTheNamesOfTheDatabase() throws Exception {
    try (Server server = Shop.start(0, Path.of("../../example/shop/weave.yaml"), "names");
        var connection = DriverManager.getConnection("jdbc:h2:mem:names")) {
      new Http(server.uri()).send("POST", "/articles", "{\"label\":\"Pen\",\"price\":1.10}");
      var rows = connection.createStatement().executeQuery("select \"product_name\" from \"product\"");
      assertTrue(rows.next());
      assertEquals("Pen", rows.getString(1));
    }
  }

  @Test
  void currenciesComeFromCode() throws Exception {
    try (Server server = Shop.start(0, Path.of("../../example/shop/weave.yaml"), "currencies")) {
      var franc = new Http(server.uri()).send("GET", "/currencies/CHF", "").body();
      assertEquals("Swiss franc", franc.path("name").asText());
    }
  }

  @Test
  void maxPriceIsAQueryOfItsOwn() throws Exception {
    try (Server server = Shop.start(0, Path.of("../../example/shop/weave.yaml"), "price")) {
      Http http = new Http(server.uri());
      for (String price : new String[] {"1", "2.5", "3"}) {
        http.send("POST", "/articles", "{\"label\":\"A\",\"available\":true,\"price\":" + price + "}");
      }
      assertEquals(2, http.send("GET", "/articles?maxPrice=2.5", "").body().size());
      // It combines with everything the default does.
      var page = http.send("GET", "/articles?maxPrice=2.5&available=true&sort=-price&limit=1", "");
      assertEquals("2.5", page.body().path(0).path("price").asText());
      assertEquals(1, page.body().size());
      assertEquals("2", page.headers().firstValue("X-Total-Count").orElseThrow());
    }
  }

  @Test
  void aUseCaseHookCanNarrowEverySearch() throws Exception {
    Registry registry = Shop.registry("narrow").hook("onlyAvailable", Query.class, Page.class, call ->
        call.input().parameters().put("available", true));
    Path file = weaveFile("driven.query: priceLimit",
        "driven.query: priceLimit\n      usecase.beforeList: onlyAvailable");
    try (Server server = new Server(0, Weaver.weave(file, registry))) {
      Http http = new Http(server.uri());
      http.send("POST", "/articles", "{\"label\":\"A\",\"price\":1,\"available\":true}");
      http.send("POST", "/articles", "{\"label\":\"B\",\"price\":1,\"available\":false}");
      assertEquals(1, http.send("GET", "/articles?available=false", "").body().size());
      assertEquals("A", http.send("GET", "/articles", "").body().path(0).path("label").asText());
    }
  }

  @Test
  void numbersThatDoNotFitAreRejected() throws Exception {
    try (Server server = Shop.start(0, Path.of("../../example/shop/weave.yaml"), "integers")) {
      Http http = new Http(server.uri());
      String contract = "{\"title\":\"A\",\"months\":99999999999999999999}";
      assertEquals(400, http.send("POST", "/contracts", contract).status());
      assertEquals(400, http.send("GET", "/customers?offset=99999999999999999999", "").status());
      assertEquals(400, http.send("GET", "/articles?maxPrice=1e999999", "").status());
    }
  }

  @Test
  void numbersKeepTheirNotation() throws Exception {
    try (Server server = Shop.start(0, Path.of("../../example/shop/weave.yaml"), "numbers")) {
      URI articles = server.uri().resolve("/articles");
      new Http(server.uri()).send("POST", "/articles", "{\"label\":\"Car\",\"price\":1000}");
      try (var body = articles.toURL().openConnection(java.net.Proxy.NO_PROXY).getInputStream()) {
        String text = new String(body.readAllBytes());
        assertTrue(text.contains("\"price\":1000}"), text);
      }
    }
  }

  @Test
  void malformedJsonIsRejected() throws Exception {
    try (Server server = Shop.start(0, Path.of("../../example/shop/weave.yaml"), "malformed")) {
      Http http = new Http(server.uri());
      assertEquals(400, http.send("POST", "/customers", "{").status());
      assertEquals(400, http.send("POST", "/customers", "").status());
      assertEquals(400, http.send("POST", "/customers", "[]").status());
    }
  }

  @Test
  void everyHookPointIsCalled() throws Exception {
    StringBuilder hooks = new StringBuilder("/customers:\n    hooks:\n      driven.query: markQuery\n");
    for (String layer : List.of("driving", "usecase", "driven")) {
      for (String phase : List.of("before", "after")) {
        for (String operation : List.of("List", "Create", "Read", "Update", "Delete")) {
          hooks.append("      ").append(layer).append('.').append(phase).append(operation).append(": mark\n");
        }
      }
    }
    var calls = new java.util.concurrent.atomic.AtomicInteger();
    Registry registry = Shop.registry("hooks").hook("mark", Object.class, Object.class, call -> calls.incrementAndGet()).queryHook("markQuery", (parameters, conditions) -> calls.incrementAndGet());
    Path file = weaveFile("/customers: {}\n", hooks.toString());
    try (Server server = new Server(0, Weaver.weave(file, registry))) {
      Http http = new Http(server.uri());
      // before and after in each of the three parts
      String path = "/customers/"
          + http.send("POST", "/customers", "{\"name\":\"A\"}").body().path("id").asText();
      assertEquals(6, calls.getAndSet(0));
      http.send("GET", path, "");
      assertEquals(6, calls.getAndSet(0));
      // the same, and the query hook
      assertEquals(1, http.send("GET", "/customers", "").body().size());
      assertEquals(7, calls.getAndSet(0));
      // the same, and the driven adapter reads the existing item first: before and after
      assertEquals("B", http.send("PUT", path, "{\"name\":\"B\"}").body().path("name").asText());
      assertEquals(8, calls.getAndSet(0));
      assertEquals(204, http.send("DELETE", path, "").status());
      assertEquals(8, calls.getAndSet(0));
    }
  }

  @Test
  void hooksAlsoWorkOnAReplacedPart() throws Exception {
    Registry registry = Shop.registry("replaced").hook("onlyFrancs", Query.class, Page.class, call ->
        call.output(new Page(
            call.output().items().stream().filter(c -> c.path("id").asText().equals("CHF")).toList(), 1)));
    Path file = weaveFile("driven: fixedCurrencies",
        "driven: fixedCurrencies\n    hooks:\n      driven.afterList: onlyFrancs");
    try (Server server = new Server(0, Weaver.weave(file, registry))) {
      var currencies = new Http(server.uri()).send("GET", "/currencies", "").body();
      assertEquals(1, currencies.size());
      assertEquals("CHF", currencies.path(0).path("id").asText());
    }
  }

  @Test
  void aHookAfterDeleteSeesWhatWasDeleted() throws Exception {
    var deleted = new java.util.ArrayList<String>();
    Registry registry = Shop.registry("deleted").hook("remember", String.class, ObjectNode.class, call ->
        deleted.add(call.output().path("name").asText()));
    Path file = weaveFile("/customers: {}\n", "/customers:\n    hooks:\n      usecase.afterDelete: remember\n");
    try (Server server = new Server(0, Weaver.weave(file, registry))) {
      Http http = new Http(server.uri());
      String id = http.send("POST", "/customers", "{\"name\":\"A\"}").body().path("id").asText();
      http.send("DELETE", "/customers/" + id, "");
      assertEquals(List.of("A"), deleted);
    }
  }

  @ParameterizedTest
  @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
      /customers: {}                | /clients: {}                       | /clients: woven, but there is no usable resource
      /customers: {}                | /clients: {}                       | /customers: in the contract, but not woven
      usecase.beforeCreate: limitDuration | usecase.beforeCreate: limitDurations | hook 'limitDurations' is not registered
      usecase.beforeCreate          | usecase.beforeSave                 | usecase.beforeSave
      columns: { label:             | columns: { lable:                  | the contract has no property 'lable'
      product_name                  | "product name"                     | 'product name' is not a valid table or column name
      product_name                  | price                              | two properties share a column
      usecase.beforeUpdate          | usecase.beforeRead                 | usecase.beforeRead
      usecase.beforeUpdate          | usecase.beforeDelete               | has no effect, because the contract has no such operation
      driven: fixedCurrencies  | driven: fixed                 | driven adapter 'fixed' is not registered
      driven: fixedCurrencies  | { driven: fixedCurrencies, table: x } | table and columns have no effect
      driven: fixedCurrencies       | { driven: fixedCurrencies, hooks: { driven.query: priceLimit } } | driven.query has no effect with driven adapter
      driven.query: priceLimit | driving.afterRead: limitDuration      | parameter 'maxPrice' is neither a property nor
      note: reason                  | note: because                      | the request body of the contract has no property 'because'
      note: reason                  | notes: reason                      | the contract has no property 'notes'
      note: reason                  | text: reason                       | 'text' must be a read-only property
      note: reason                  | status: reason                     | 'status' must be a read-only property
      , set: { note: reason }       | ``                                 | nothing uses the input 'reason'
      to: open }                    | to: open, set: { note: note } }    | the request body of the contract has no property 'note'
      """)
  void mistakesAreReportedBeforeTheFirstRequest(String text, String replacement, String message)
      throws Exception {
    Path file = weaveFile(text, replacement);
    var error = assertThrows(IllegalArgumentException.class,
        () -> Weaver.weave(file, Shop.registry("mistakes")));
    assertTrue(error.getMessage().contains(message), error.getMessage());
  }

  @ParameterizedTest
  @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
      reason: { type: string, minLength: 3, maxLength: 200 } | reason: { type: integer } | 'reason' has other values than 'note'
      schemas/Refusal"                                       | schemas/Refused"          | needs an application/json schema of type object
      delete: { responses: { "204": { description: Deleted } } } | delete: { requestBody: { content: {} }, responses: { "204": { description: Deleted } } } | DELETE /customers/{id}: a request body is not supported here
      """)
  void anInputThatWouldGetLostIsReported(String text, String replacement, String message) throws Exception {
    Path file = weaveFile("", "");
    String contract = Files.readString(directory.resolve("openapi.yaml"));
    assertTrue(contract.contains(text), text);
    Files.writeString(directory.resolve("openapi.yaml"), contract.replace(text, replacement));
    var error = assertThrows(IllegalArgumentException.class, () -> Weaver.weave(file, Shop.registry("inputs")));
    assertTrue(error.getMessage().contains(message), error.getMessage());
  }

  @Test
  void aMessageCannotGiveARequiredInput() throws Exception {
    for (String name : List.of("openapi.yaml", "asyncapi.yaml", "weave.yaml")) {
      Files.copy(Path.of("../../example/library/" + name), directory.resolve(name));
    }
    String action = "  /loans/{id}/return:\n    parameters: [ { $ref: \"#/components/parameters/id\" } ]\n    post: {";
    String contract = Files.readString(directory.resolve("openapi.yaml"));
    assertTrue(contract.contains(action));
    Files.writeString(directory.resolve("openapi.yaml"), contract.replace(action, action
        + " requestBody: { required: true, content: { application/json: { schema: { type: object, properties: { note: { type: string } } } } } },"));
    var error = assertThrows(IllegalArgumentException.class,
        () -> Library.start(0, directory.resolve("weave.yaml"), "messageInput", new InMemoryBroker()));
    assertTrue(error.getMessage().contains("a message cannot give the input that 'return' requires"), error.getMessage());
  }

  @Test
  void aTypoInTheWeaveFileIsReported() throws Exception {
    Path file = weaveFile("table: product", "tabel: product");
    var error = assertThrows(IllegalArgumentException.class,
        () -> Weaver.weave(file, Shop.registry("typo")));
    assertTrue(error.getMessage().contains("tabel"), error.getMessage());
  }

  @ParameterizedTest
  @CsvSource(delimiter = '|', textBlock = """
      proposed.months | proposed.title
      proposed.months | proposed.id
      proposed.months | proposed.unknown
      proposed.months | stored.months
      rule: limitDuration | rule: unknown
      """)
  void wrongRuleSourcesAreRejectedAtStartup(String original, String replacement) throws Exception {
    Path file = weaveFile(original, replacement);
    assertThrows(IllegalArgumentException.class, () -> Shop.start(0, file, "invalidRule").close());
  }

  @ParameterizedTest
  @ValueSource(strings = {"month <= 60", "months + <= 60", "unknown(months)"})
  void invalidRuleExpressionsAreRejectedAtStartup(String expression) throws Exception {
    Path file = weaveFile("openapi: openapi.yaml", "openapi: openapi.yaml");
    Path rules = directory.resolve("rules.yaml");
    Files.writeString(rules, Files.readString(rules).replace("months <= 60", expression));
    assertThrows(IllegalArgumentException.class, () -> Shop.start(0, file, "invalidRule").close());
  }

  @Test
  void aBoundRuleAndARegisteredHookWithTheSameNameAreRejected() throws Exception {
    Path file = weaveFile("openapi: openapi.yaml", "openapi: openapi.yaml");
    Registry registry = Shop.registry("ambiguous").hook("limitDuration", ObjectNode.class, ObjectNode.class, call -> {});
    var error = assertThrows(IllegalArgumentException.class, () -> Weaver.weave(file, registry));
    assertTrue(error.getMessage().contains("has a rule binding and a registered hook"), error.getMessage());
  }

  @Test
  void duplicateRuleEntriesAreRejected() throws Exception {
    Path file = weaveFile("openapi: openapi.yaml", "openapi: openapi.yaml");
    Path rules = directory.resolve("rules.yaml");
    Files.writeString(rules, Files.readString(rules) + "  result: months <= 61\n");
    var error = assertThrows(IllegalArgumentException.class, () -> Shop.start(0, file, "duplicateRule").close());
    assertTrue(error.getMessage().contains("duplicate key"), error.getMessage());
  }

  @Test
  void sourceMustGuaranteeValuesInTheRuleEnumeration() throws Exception {
    Path file = weaveFile("inputs: {months: proposed.months}", "inputs: {title: proposed.title}");
    Files.writeString(directory.resolve("rules.yaml"), """
        limitDuration:
          inputs: {title: [Draft, Renew]}
          result: title == 'Draft'
        """);
    var error = assertThrows(IllegalArgumentException.class, () -> Shop.start(0, file, "enumMismatch").close());
    assertTrue(error.getMessage().contains("outside the rule input contract"), error.getMessage());
  }

  @Test
  void sourceMustGuaranteeTheNumericBoundsOfTheRule() throws Exception {
    Path file = weaveFile("openapi: openapi.yaml", "openapi: openapi.yaml");
    Files.writeString(directory.resolve("rules.yaml"), """
        limitDuration:
          inputs: {months: 'openapi#/components/parameters/limit/schema'}
          result: months <= 60
        """);
    var error = assertThrows(IllegalArgumentException.class, () -> Shop.start(0, file, "boundMismatch").close());
    assertTrue(error.getMessage().contains("outside the rule input contract"), error.getMessage());
  }

  @Test
  void anUpdateKeepsWhatIsReadOnly() throws Exception {
    for (String name : List.of("asyncapi.yaml", "weave.yaml")) {
      Files.copy(Path.of("../../example/library", name), directory.resolve(name));
    }
    String contract = Files.readString(Path.of("../../example/library/openapi.yaml"));
    String action = "  /loans/{id}/approve:";
    assertTrue(contract.contains(action));
    Files.writeString(directory.resolve("openapi.yaml"), contract.replace(action, """
            put:
              requestBody: { $ref: "#/components/requestBodies/Loan" }
              responses: { "200": { $ref: "#/components/responses/Loan" } }
        """.replace("    put", "put").indent(0).replaceAll("(?m)^", "    ") + action));
    try (Server server = Library.start(0, directory.resolve("weave.yaml"), "readonly", new InMemoryBroker())) {
      Http http = new Http(server.uri());
      String loan = "{\"bookId\":\"b\",\"memberId\":\"m\",\"days\":14}";
      String path = "/loans/" + http.send("POST", "/loans", loan).body().path("id").asText();
      var updated = http.send("PUT", path, loan.replace("14", "7"));
      assertEquals(200, updated.status(), () -> "" + updated.body());
      assertEquals("requested", updated.body().path("status").asText());
      assertEquals(7, http.send("GET", path, "").body().path("days").asInt());
      assertEquals(200, http.send("POST", path + "/approve", "").status());
    }
  }

  @Test
  void sendingAMessageDoesNotRunTheHooksOfTheStoreAgain() throws Exception {
    for (String name : List.of("asyncapi.yaml", "openapi.yaml")) {
      Files.copy(Path.of("../../example/masterdata/catalog", name), directory.resolve(name));
    }
    Files.writeString(directory.resolve("weave.yaml"),
        Files.readString(Path.of("../../example/masterdata/catalog/weave.yaml"))
            + "    hooks:\n      driven.beforeCreate: mark\n");
    var calls = new java.util.concurrent.atomic.AtomicInteger();
    InMemoryBroker broker = new InMemoryBroker();
    Registry registry = Shop.registry("once").with(MessageDelegate.aspect(broker))
        .hook("mark", Object.class, Object.class, call -> calls.incrementAndGet());
    try (Server server = new Server(0, Weaver.weave(directory.resolve("weave.yaml"), registry))) {
      assertEquals(201, new Http(server.uri()).send("POST", "/products", "{\"name\":\"Lamp\"}").status());
      assertEquals(1, calls.get());
      assertEquals(1, broker.published("product.created").size());
    }
  }

  @Test
  void hooksOfTheUseCaseRunForWhatOnlyMessagesBring() throws Exception {
    Path weave = Path.of("../../conformance/declarations/fixtures/hook-on-received/weave.yaml");
    List<String> operations = new java.util.ArrayList<>();
    InMemoryBroker broker = new InMemoryBroker();
    Registry registry = Shop.registry("received-hooks").with(MessageDelegate.aspect(broker))
        .hook("check", Object.class, Object.class, call -> operations.add(call.operation().toString()))
        .hook("note", Object.class, Object.class, call -> operations.add(call.operation().toString()));
    Weaver.weave(weave, registry);
    var lamp = new com.fasterxml.jackson.databind.ObjectMapper().createObjectNode().put("id", "p1").put("name", "Lamp");
    for (String channel : List.of("product.created", "product.updated", "product.deleted")) broker.publish(channel, lamp);
    assertEquals(List.of("Create", "Update", "Delete"), operations);
  }

  @Test
  void hooksAtTheStoreAreNamedAsDeprecated() throws Exception {
    assertEquals(List.of("/contracts: hook driven.beforeCreate is deprecated, because a store only keeps items. Use a hook of the use case"),
        Weaver.deprecations(weaveFile("usecase.beforeCreate: limitDuration", "driven.beforeCreate: mark")));
  }

  @Test
  void aReceiverThatFailsDoesNotFailTheSender() throws Exception {
    InMemoryBroker broker = new InMemoryBroker();
    broker.subscribe("product.created", message -> {
      throw new IllegalStateException("no room");
    });
    try (Server server = cloud.debraighter.hexagon.start.Start.start(
        Path.of("../../example/masterdata/catalog/weave.yaml"), 0, "failing-receiver", broker)) {
      Http http = new Http(server.uri());
      var created = http.send("POST", "/products", "{\"name\":\"Lamp\"}");
      assertEquals(201, created.status());
      assertEquals(200, http.send("GET", "/products/" + created.body().path("id").asText(), "").status());
      assertEquals(List.of("product.created: no room"), broker.failures());
    }
  }

  /** The example weave file with one change. */
  private Path weaveFile(String text, String replacement) throws Exception {
    Files.copy(Path.of("../../example/shop/openapi.yaml"), directory.resolve("openapi.yaml"));
    Files.copy(Path.of("../../example/shop/rules.yaml"), directory.resolve("rules.yaml"));
    String original = Files.readString(Path.of("../../example/shop/weave.yaml"));
    assertTrue(original.contains(text), text);
    return Files.writeString(directory.resolve("weave.yaml"), original.replace(text, replacement));
  }
}
