package cloud.debraighter.hexagon.examples;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cloud.debraighter.hexagon.Aspect;
import cloud.debraighter.hexagon.Call;
import cloud.debraighter.hexagon.Hook;
import cloud.debraighter.hexagon.Part;
import cloud.debraighter.hexagon.generator.Generator;
import cloud.debraighter.hexagon.messages.Broker;
import cloud.debraighter.hexagon.messages.InMemoryBroker;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;
import javax.sql.DataSource;
import javax.tools.ToolProvider;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Tests what the contracts do not say: handwritten code, the auto-configuration and the generator itself. */
class SpringDifferencesTest {
  private static final Path EXAMPLES = Path.of("../../example");

  @TempDir Path directory;

  @ParameterizedTest
  @ValueSource(strings = {"usecase.beforeCreate", "usecase.beforeUpdate"})
  void slimShopRequiresTheDurationRuleBeforeServing(String point) throws Exception {
    Files.copy(EXAMPLES.resolve("shop/openapi.yaml"), directory.resolve("openapi.yaml"));
    Files.copy(EXAMPLES.resolve("shop/rules.yaml"), directory.resolve("rules.yaml"));
    String original = Files.readString(EXAMPLES.resolve("shop/weave.yaml"));
    Path weave = Files.writeString(directory.resolve("weave.yaml"), original.replace(point + ": limitDuration", ""));
    var error = assertThrows(IllegalArgumentException.class, () -> {
      try (var ignored = SpringApplications.slim(cloud.debraighter.spring.slim.shop.ShopApplication.class,
          weave, new InMemoryBroker())) {}
    });
    assertTrue(error.getMessage().contains("/contracts requires " + point + ": limitDuration"), error::getMessage);
  }

  @ParameterizedTest
  @ValueSource(booleans = {true, false})
  void anInvalidRuleStopsBothGenerators(boolean slim) throws Exception {
    for (String name : List.of("openapi.yaml", "weave.yaml")) {
      Files.copy(EXAMPLES.resolve("shop/" + name), directory.resolve(name));
    }
    Files.writeString(directory.resolve("rules.yaml"),
        Files.readString(EXAMPLES.resolve("shop/rules.yaml")).replace("months <= 60", "month <= 60"));
    Path target = directory.resolve("generated");
    var error = assertThrows(IllegalArgumentException.class, () ->
        Generator.generate(slim, directory.resolve("weave.yaml"), "org.example.invalid", target));
    assertTrue(error.getMessage().contains("month"), error::getMessage);
    assertTrue(Files.notExists(target));
  }

  @Test
  void readableRulesAreGeneratedWithoutAHexagonDependency() throws Exception {
    Path target = directory.resolve("readable");
    Generator.generate(false, EXAMPLES.resolve("shop/weave.yaml"), "org.example.shop", target);
    assertTrue(Files.readString(target.resolve("pom.xml")).lines()
        .noneMatch(line -> line.contains("cloud.debraighter")));
    try (Stream<Path> sources = Files.walk(target.resolve("src/generated/java"))) {
      List<Path> javaSources = sources.filter(path -> path.toString().endsWith(".java")).toList();
      assertTrue(javaSources.stream().anyMatch(path -> path.getFileName().toString().equals("LimitDuration.java")));
      for (Path source : javaSources) {
        assertTrue(!Files.readString(source).contains("import cloud.debraighter"), source::toString);
      }
    }
  }

  @ParameterizedTest
  @ValueSource(strings = {"readable", "slim"})
  void theShopHasItsQueryAndItsCurrencies(String kind) throws Exception {
    InMemoryBroker broker = new InMemoryBroker();
    try (ConfigurableApplicationContext shop = kind.equals("slim")
        ? SpringApplications.slim(cloud.debraighter.spring.slim.shop.ShopApplication.class, EXAMPLES.resolve("shop/weave.yaml"), broker)
        : SpringApplications.readable(cloud.debraighter.spring.readable.shop.ShopApplication.class, null, broker)) {
      Http http = new Http(SpringApplications.uri(shop));
      assertEquals("Swiss franc", http.send("GET", "/currencies/CHF", "").body().path("name").asText());
      for (String price : new String[] {"1", "2.5", "3"}) {
        http.send("POST", "/articles", "{\"label\":\"A\",\"available\":true,\"price\":" + price + "}");
      }
      var page = http.send("GET", "/articles?maxPrice=2.5&available=true&sort=-price&limit=1", "");
      assertEquals("2.5", page.body().path(0).path("price").asText());
      assertEquals("2", page.headers().firstValue("X-Total-Count").orElseThrow());
      // The condition of the hook is an "or" and must not swallow the ones of the contract.
      assertEquals(0, http.send("GET", "/articles?maxPrice=2.5&available=false", "").body().size());
      for (String wrong : new String[] {"{\"title\":5,\"months\":1}", "{\"title\":\"A\",\"months\":\"1\"}",
          "{\"title\":\"A\",\"months\":1.5}", "{\"title\":\"A\",\"months\":99999999999999999999}", "[]", "{", ""}) {
        assertEquals(400, http.send("POST", "/contracts", wrong).status(), wrong);
      }
      assertEquals(400, http.send("GET", "/articles?limit=1&limit=2", "").status());
    }
  }

  @Test
  void theSlimShopServesThePage() throws Exception {
    try (var shop = SpringApplications.slim(cloud.debraighter.spring.slim.shop.ShopApplication.class,
        EXAMPLES.resolve("shop/weave.yaml"), new InMemoryBroker())) {
      UiTest.check(SpringApplications.uri(shop));
    }
  }

  @Test
  void theReadableCodeSaysThatItHasNoPage() throws Exception {
    Files.copy(EXAMPLES.resolve("masterdata/catalog/openapi.yaml"), directory.resolve("openapi.yaml"));
    Files.writeString(directory.resolve("ui.yaml"), "title: Catalog");
    Files.writeString(directory.resolve("weave.yaml"), "openapi: openapi.yaml\nui: ui.yaml\nresources: { /products: {} }\n");
    var error = assertThrows(IllegalArgumentException.class, this::generate);
    assertTrue(error.getMessage().contains("the readable code has no pages"), error::getMessage);
  }

  @ParameterizedTest
  @CsvSource({"tasks, /tasks: the readable code has no ETag and no If-Match",
      "expenses, /expenses: the readable code does not check who may do what"})
  void theReadableCodeSaysWhatItLeavesOut(String example, String message) throws Exception {
    Files.copy(EXAMPLES.resolve(example + "/openapi.yaml"), directory.resolve("openapi.yaml"));
    Files.copy(EXAMPLES.resolve(example + "/weave.yaml"), directory.resolve("weave.yaml"));
    var error = assertThrows(IllegalArgumentException.class, this::generate);
    assertTrue(error.getMessage().contains(message), error::getMessage);
  }

  @Test
  void theReadableCodeKnowsNoConsecutiveNumbers() throws Exception {
    refuses("numbers/whole", "/bills: the readable code knows no consecutive numbers");
  }

  @Test
  void theReadableCodeKnowsNoGroups() throws Exception {
    refuses("groups/month", "/sales: the readable code knows no groups of other items");
  }

  @Test
  void theReadableCodeKnowsNoHistory() throws Exception {
    refuses("../../sql/fixtures/history", "/bill-changes: the readable code knows no history of other items");
  }

  @Test
  void theReadableCodeKnowsNoFilesOfItems() throws Exception {
    refuses("../../sql/fixtures/files", "/bill-files: the readable code knows no files at other items");
  }

  @Test
  void theReadableCodeKnowsNoActionsThatAreDueByThemselves() throws Exception {
    refuses("due/after", "/bills: the readable code knows no actions that are due by themselves");
  }

  @Test
  void theReadableCodeKnowsNoActionsWithSeveralItems() throws Exception {
    refuses("together/fits", "/bills: the readable code knows no actions with several items");
  }

  @Test
  void theReadableCodeKnowsNoValuesThatStandInForMissingOnes() throws Exception {
    refuses("first/proposed", "/entries: the readable code knows no rules with a value that stands in for a missing one");
  }

  @Test
  void theReadableCodeKnowsNoPropertiesThatOnlySomePersonsSee() throws Exception {
    refuses("seen/open", "/hours: the readable code knows no properties that only some persons see");
  }

  private void refuses(String name, String message) throws Exception {
    Path fixture = Path.of("../../conformance/declarations/fixtures", name).toAbsolutePath().normalize();
    for (String file : List.of("openapi.yaml", "rules.yaml", "weave.yaml")) {
      if (Files.exists(fixture.resolve(file))) Files.copy(fixture.resolve(file), directory.resolve(file));
    }
    var error = assertThrows(IllegalArgumentException.class, this::generate);
    assertTrue(error.getMessage().contains(message), error::getMessage);
  }

  /** There is no code for a list in an item and none for a rule before an action. Both names are in the message. */
  @Test
  void theReadableCodeKnowsNoListAndNoRuleOnAnAction() throws Exception {
    Files.writeString(directory.resolve("openapi.yaml"), """
        openapi: 3.1.0
        info: { title: Claims, version: 1.0.0 }
        paths:
          /claims:
            post:
              requestBody: { required: true, content: { application/json: { schema: { $ref: "#/components/schemas/Claim" } } } }
              responses: { "201": { description: OK, content: { application/json: { schema: { $ref: "#/components/schemas/Claim" } } } } }
          /claims/{id}/pay:
            parameters: [ { name: id, in: path, required: true, schema: { type: string } } ]
            post: { responses: { "200": { description: OK, content: { application/json: { schema: { $ref: "#/components/schemas/Claim" } } } } } }
        components:
          schemas:
            Claim:
              type: object
              required: [id, amount, status]
              properties:
                id: { type: string, readOnly: true }
                amount: { type: number }
                lines: { type: array, items: { type: string } }
                status: { type: string, readOnly: true, enum: [open, paid], default: open }
        """);
    Files.writeString(directory.resolve("rules.yaml"), "small: { inputs: { amount: number }, result: amount < 100 }\n");
    Files.writeString(directory.resolve("weave.yaml"), """
        openapi: openapi.yaml
        rules: rules.yaml
        resources:
          /claims:
            state: status
            actions: { pay: { from: open, to: paid } }
            hooks: { usecase.beforePay: small }
            ruleBindings: { small: { rule: small, inputs: { amount: stored.amount } } }
        """);
    String message = assertThrows(IllegalArgumentException.class, this::generate).getMessage();
    assertTrue(message.contains("/claims: 'lines' is not a string, integer, number or boolean"), message);
    assertTrue(message.contains("/claims: the generator has no code for the rule 'small' at usecase.beforePay"), message);
  }

  /** Whatever is generated keeps the contracts, so the two kinds can also talk to each other. */
  @Test
  void aReadableLibraryAndASlimDeskShareABroker() throws Exception {
    InMemoryBroker broker = new InMemoryBroker();
    try (var first = SpringApplications.readable(cloud.debraighter.spring.readable.library.LibraryApplication.class,
            cloud.debraighter.spring.readable.library.MessageBroker.class, broker);
        var second = SpringApplications.slim(
            cloud.debraighter.spring.slim.desk.DeskApplication.class, EXAMPLES.resolve("desk/weave.yaml"), broker)) {
      Http library = new Http(SpringApplications.uri(first));
      Http desk = new Http(SpringApplications.uri(second));
      String id = library.send("POST", "/loans", "{\"bookId\":\"book-1\",\"memberId\":\"member-1\",\"days\":14}")
          .body().path("id").asText();
      library.send("POST", "/loans/" + id + "/approve", "");
      desk.send("POST", "/pickups/" + id + "/collect", "");
      desk.send("POST", "/pickups/" + id + "/return", "");
      assertEquals("returned", library.send("GET", "/loans/" + id, "").body().path("status").asText());
    }
  }

  @Configuration
  @EnableAutoConfiguration
  static class OnlyMessages {
    static final Map<String, ObjectNode> ITEMS = new TreeMap<>();

    /** Has the name of a default, and so replaces it. */
    @Bean
    Aspect ownStore() {
      return registry -> registry.driven("sql", resource -> new Part(resource, Hook.Layer.DRIVEN) {
        @Override
        protected void create(Call<ObjectNode, ObjectNode> call) {
          ITEMS.put(call.input().path("id").asText(), call.input());
          call.output(call.input());
        }
      });
    }
  }

  /** No web server, no OpenAPI contract and no database. If there is one, the own store still wins. */
  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  void anApplicationMayConsistOfMessagesOnly(boolean database) throws Exception {
    OnlyMessages.ITEMS.clear();
    Path weave = Files.writeString(directory.resolve("weave.yaml"), "asyncapi: "
        + EXAMPLES.toAbsolutePath().normalize() + "/masterdata/sales/asyncapi.yaml\n"
        + "resources: { /products: { receive: { product.created: create } } }");
    try (var application = new SpringApplicationBuilder(OnlyMessages.class).web(WebApplicationType.NONE)
        .run("--hexagon.weave=" + weave, "--spring.autoconfigure.exclude="
            + (database ? "" : "org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration"))) {
      assertEquals(database, application.getBeanProvider(DataSource.class).stream().findAny().isPresent());
      assertEquals(database, application.containsBean("sqlAspect"));
      application.getBean(Broker.class).publish("product.created",
          JsonNodeFactory.instance.objectNode().put("id", "1").put("name", "Lamp"));
      assertEquals("Lamp", OnlyMessages.ITEMS.get("1").path("name").asText());
    }
  }

  @Test
  void everyHookPointHasItsPlaceInTheReadableCode() throws Exception {
    Files.copy(EXAMPLES.resolve("library/asyncapi.yaml"), directory.resolve("asyncapi.yaml"));
    Files.copy(EXAMPLES.resolve("library/openapi.yaml"), directory.resolve("openapi.yaml"));
    StringBuilder hooks = new StringBuilder("resources:\n  /books:\n    hooks:\n      driven.query: ownQuery\n");
    int points = 0;
    for (String layer : List.of("driving", "usecase", "driven")) {
      for (String operation : List.of("List", "Create", "Read", "Update", "Delete")) {
        for (String phase : List.of("before", "after")) {
          hooks.append("      ").append(layer).append('.').append(phase).append(operation).append(": hook").append(points++).append('\n');
        }
      }
    }
    String weave = Files.readString(EXAMPLES.resolve("library/weave.yaml"))
        .replace("resources:\n  /books: {}\n", hooks)
        + "      driving.beforeReturn: a\n      driving.afterReturn: b\n      usecase.beforeReturn: c\n      usecase.afterReturn: d\n";
    Files.writeString(directory.resolve("weave.yaml"), weave);
    compile(generate());
  }

  /** Runs the generator and returns the directory of the sources. */
  private Path generate() throws Exception {
    Generator.generate(false, directory.resolve("weave.yaml"), "org.example.all", directory.resolve("all"));
    return directory.resolve("all/src/generated/java");
  }

  private void compile(Path sources) throws Exception {
    var compiler = ToolProvider.getSystemJavaCompiler();
    StringWriter messages = new StringWriter();
    try (Stream<Path> files = Files.walk(sources); var manager = compiler.getStandardFileManager(null, null, null)) {
      var units = manager.getJavaFileObjectsFromPaths(files.filter(file -> file.toString().endsWith(".java")).toList());
      List<String> options = List.of("-d", Files.createDirectory(directory.resolve("classes")).toString(), "-proc:none");
      assertTrue(compiler.getTask(messages, manager, null, options, null, units).call(), messages::toString);
    }
  }

  @Test
  void aRuleThatWouldGetLostIsReported() throws Exception {
    Files.copy(EXAMPLES.resolve("masterdata/catalog/asyncapi.yaml"), directory.resolve("asyncapi.yaml"));
    Files.copy(EXAMPLES.resolve("masterdata/catalog/weave.yaml"), directory.resolve("weave.yaml"));
    String contract = Files.readString(EXAMPLES.resolve("masterdata/catalog/openapi.yaml"));
    Files.writeString(directory.resolve("openapi.yaml"),
        contract.replace("sku: { type: string, maxLength: 64 }", "sku: { type: string, maxLength: 64, format: uri }"));
    var error = assertThrows(IllegalArgumentException.class, this::generate);
    assertTrue(error.getMessage().contains("no Java for the format 'uri' of 'sku'"), error.getMessage());
  }

  /** Names that the generated code needs itself get a suffix, wherever they come from. */
  @ParameterizedTest
  @ValueSource(strings = {"Service", "Email", "Page", "Search", "Object", "Repository", "Id"})
  void aNameThatIsTakenStillCompiles(String schema) throws Exception {
    Files.writeString(directory.resolve("openapi.yaml"),
        Files.readString(EXAMPLES.resolve("masterdata/catalog/openapi.yaml")).replace("schemas/Product", "schemas/" + schema)
            .replace("    Product:\n      type: object", "    " + schema + ":\n      type: object")
            .replace("get: { responses: { \"200\": { $ref: \"#/components/responses/Products\"", "get: { parameters: [ "
                + "{ name: search, in: query, schema: { type: string } }, { name: service, in: query, schema: { type: string } } ], "
                + "responses: { \"200\": { $ref: \"#/components/responses/Products\""));
    Files.writeString(directory.resolve("asyncapi.yaml"),
        Files.readString(EXAMPLES.resolve("masterdata/catalog/asyncapi.yaml")).replace("schemas/Product", "schemas/" + schema));
    Files.writeString(directory.resolve("weave.yaml"), Files.readString(EXAMPLES.resolve("masterdata/catalog/weave.yaml"))
        + "    hooks: { driven.query: optional, usecase.beforeCreate: validator, usecase.beforeUpdate: validator, usecase.afterRead: service }\n");
    Path sources = generate();
    try (Stream<Path> files = Files.walk(sources)) {
      assertTrue(files.anyMatch(file -> file.endsWith("products/OptionalHook.java")));
    }
    compile(sources);
  }

  @ParameterizedTest
  @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
      sku: { type: string, maxLength: 64 } | sku: { type: string, enum: [in-stock, in_stock] } | two values of 'sku'
      sku: { type: string, maxLength: 64 } | toString: { type: string }                        | 'toString' cannot be the name
      additionalProperties: false | minProperties: 1                            | no Java for 'minProperties'
      additionalProperties: false | additionalProperties: true                  | no Java for additionalProperties
      """)
  void whatHasNoJavaIsReported(String text, String replacement, String message) throws Exception {
    Files.copy(EXAMPLES.resolve("masterdata/catalog/asyncapi.yaml"), directory.resolve("asyncapi.yaml"));
    Files.copy(EXAMPLES.resolve("masterdata/catalog/weave.yaml"), directory.resolve("weave.yaml"));
    String contract = Files.readString(EXAMPLES.resolve("masterdata/catalog/openapi.yaml"));
    assertTrue(contract.contains(text), text);
    Files.writeString(directory.resolve("openapi.yaml"), contract.replace(text, replacement));
    var error = assertThrows(IllegalArgumentException.class, this::generate);
    assertTrue(error.getMessage().contains(message), error.getMessage());
  }

  @Test
  void namesCannotCarryCode() throws Exception {
    Files.copy(EXAMPLES.resolve("masterdata/catalog/asyncapi.yaml"), directory.resolve("asyncapi.yaml"));
    Files.copy(EXAMPLES.resolve("masterdata/catalog/openapi.yaml"), directory.resolve("openapi.yaml"));
    Files.writeString(directory.resolve("weave.yaml"), "openapi: openapi.yaml\nresources:\n  /products:\n"
        + "    table: 't\" (x int); drop table \"u'\n");
    var error = assertThrows(IllegalArgumentException.class, this::generate);
    assertTrue(error.getMessage().contains("is not a valid table or column name"), error.getMessage());
  }

  @Test
  void whatWasWrittenByHandSurvivesTheGenerator() throws Exception {
    Path weave = EXAMPLES.resolve("masterdata/catalog/weave.yaml");
    Path project = directory.resolve("catalog");
    Generator.generate(false, weave, "org.example.catalog", project);
    Path own = Files.writeString(project.resolve("src/generated/java/org/example/catalog/Own.java"), "class Own {}\n");
    Files.write(project.resolve("src/generated/.DS_Store"), new byte[] {(byte) 0xff, (byte) 0xfe});
    Files.writeString(project.resolve("pom.xml"), "mine");
    Generator.generate(false, weave, "org.example.catalog", project);
    assertTrue(Files.exists(own));
    assertEquals("mine", Files.readString(project.resolve("pom.xml")));
  }
}
