package cloud.debraighter.hexagon.examples;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cloud.debraighter.hexagon.messages.InMemoryBroker;
import cloud.debraighter.hexagon.rest.Server;
import cloud.debraighter.hexagon.start.Start;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.junit.jupiter.api.io.TempDir;

/** A person adds photos and receipts to an item, looks at them and deletes them, all on the page of the item. */
@EnabledIfEnvironmentVariable(named = Browser.PROGRAM, matches = ".+")
class FilesPageTest {
  private static final String CONTRACT = """
      openapi: 3.1.0
      info: { title: Bills, version: 1.0.0 }
      paths:
        /bills:
          post:
            requestBody: { required: true, content: { application/json: { schema: { $ref: "#/components/schemas/Bill" } } } }
            responses: { "201": { description: Made, content: { application/json: { schema: { $ref: "#/components/schemas/Bill" } } } } }
        /bills/{id}:
          parameters: [ { name: id, in: path, required: true, schema: { type: string } } ]
          get: { responses: { "200": { description: OK, content: { application/json: { schema: { $ref: "#/components/schemas/Bill" } } } } } }
        /bill-files:
          get:
            parameters: [ { name: bill, in: query, schema: { type: string } } ]
            responses: { "200": { description: OK, content: { application/json: { schema: { type: array, items: { $ref: "#/components/schemas/File" } } } } } }
          post:
            requestBody: { required: true, content: { application/json: { schema: { $ref: "#/components/schemas/File" } } } }
            responses: { "201": { description: Made, content: { application/json: { schema: { $ref: "#/components/schemas/File" } } } } }
        /bill-files/{id}:
          parameters: [ { name: id, in: path, required: true, schema: { type: string } } ]
          get:
            responses:
              "200":
                description: The file, or what is known of it
                content:
                  application/json: { schema: { $ref: "#/components/schemas/File" } }
                  image/jpeg: {}
                  application/pdf: {}
          delete: { responses: { "204": { description: Gone } } }
      components:
        schemas:
          Bill:
            type: object
            required: [id, customer]
            properties:
              id: { type: string, readOnly: true }
              customer: { type: string }
          File:
            type: object
            required: [id, bill, content, type]
            properties:
              id: { type: string, readOnly: true }
              bill: { type: string }
              content: { type: string, format: byte, writeOnly: true }
              type: { type: string, enum: [image/jpeg, application/pdf] }
              name: { type: string }
              size: { type: integer, readOnly: true }
      """;
  private static final String WEAVE = """
      openapi: openapi.yaml
      ui: ui.yaml
      resources:
        /bills: {}
        /bill-files: { files: { of: /bills, item: bill, content: content, type: type, name: name, size: size, maxBytes: 2000000 } }
      """;
  private static final String PAGE = """
      pages:
        /bills: { lists: [ { list: /bill-files, by: bill, label: Receipts } ] }
        /bill-files: { menu: false }
      """;
  /** Somebody chooses files: a large picture in PNG, a receipt, a text, which the contract does not take, and one that is too large. */
  private static final String CHOSEN = """
      async () => {
        const canvas = document.createElement("canvas");
        canvas.width = 3000;
        canvas.height = 1500;
        const brush = canvas.getContext("2d");
        brush.fillStyle = "teal";
        brush.fillRect(0, 0, 3000, 1500);
        const picture = await new Promise((done) => canvas.toBlob(done, "image/png"));
        const files = new DataTransfer();
        files.items.add(new File([picture], "roof.png", { type: "image/png" }));
        files.items.add(new File(["a receipt"], "receipt.pdf", { type: "application/pdf" }));
        files.items.add(new File(["a text"], "notes.txt", { type: "text/plain" }));
        files.items.add(new File([new Uint8Array(2000001)], "scan.pdf", { type: "application/pdf" }));
        const input = document.querySelector("input[type=file]");
        input.files = files.files;
        input.dispatchEvent(new Event("change"));
        return input.accept;
      }""";

  @TempDir Path directory;
  private Browser.Tab tab;

  @Test
  void aPersonAddsFilesToAnItemAndDeletesThem() throws Exception {
    Files.writeString(directory.resolve("openapi.yaml"), CONTRACT);
    Files.writeString(directory.resolve("ui.yaml"), PAGE);
    Path weave = Files.writeString(directory.resolve("weave.yaml"), WEAVE);
    try (Browser browser = new Browser();
        Server server = Start.start(weave, 0, "jdbc:h2:mem:" + directory.getFileName(), new InMemoryBroker())) {
      String address = "http://localhost:" + server.uri().getPort();
      Browser.Person person = browser.new Person();
      tab = person.open(address + "/ui/#/bills/+");
      thing("Customer", "textbox").type("Ada");
      thing("Save", "button").click();
      thing("Receipts", "heading");

      assertEquals("image/jpeg,application/pdf", tab.value("(" + CHOSEN + ")()").asText());
      thing("Download: roof.jpg", "button");
      String problem = Browser.until(() -> tab.page().all("alert").stream().map(Browser.Tab.Thing::text)
          .filter(text -> !text.isEmpty()).findFirst().orElse(null), "no file is refused");
      assertEquals("notes.txt: this type of file is not taken here. scan.pdf is larger than 2 MB", problem);
      thing("Download: receipt.pdf", "button");
      assertNull(tab.page().find("Show: receipt.pdf", "button"), "only a picture is shown");

      thing("Show: roof.jpg", "button").click();
      int width = Browser.until(() -> {
        var shown = tab.value("document.querySelector('dialog img').naturalWidth");
        return shown == null || shown.asInt() == 0 ? null : shown.asInt();
      }, "the picture is not shown");
      assertEquals(2048, width, "a picture becomes smaller before it is sent");
      thing("Close", "button").click();

      assertEquals("a receipt", contentOf(address, "receipt.pdf"));
      int status = tab.value("""
          fetch("../bill-files").then((answer) => answer.json()).then(([{ bill }]) => fetch("../bill-files", {
            method: "POST",
            headers: { "Content-Type": "application/json" },
            body: JSON.stringify({ bill, type: "application/pdf", name: "plan.pdf", content: btoa("x".repeat(2000000)) }),
          })).then((answer) => answer.status)""").asInt();
      assertEquals(201, status, "a file may be larger than any other request");
      assertEquals("receipt.pdf: a receipt", downloaded("Download: receipt.pdf"));

      thing("Delete: receipt.pdf", "button").click();
      thing("Delete", "button").click();
      Browser.until(() -> tab.page().find("Download: receipt.pdf", "button") == null ? true : null, "the file is still there");
      thing("Download: roof.jpg", "button");

      tab.go(address + "/ui/#/bill-files");
      thing("Bill files", "heading");
      assertNull(tab.page().find("New", "link"), "a file is added at its item");
      assertTrue(tab.page().all("columnheader").stream().noneMatch(one -> one.name().equals("Content")));
      person.leave();
    }
  }

  /** What the browser is about to save. */
  private String downloaded(String button) {
    tab.value("""
        (() => {
          const made = URL.createObjectURL.bind(URL);
          URL.createObjectURL = (blob) => { window.saved = blob; return made(blob); };
          HTMLAnchorElement.prototype.click = function () { window.savedName = this.download; };
          return true;
        })()""");
    thing(button, "button").click();
    return Browser.until(() -> {
      var saved = tab.value("window.savedName && window.saved.text().then((text) => `${window.savedName}: ${text}`)");
      return saved == null ? null : saved.asText();
    }, "nothing is saved");
  }

  private String contentOf(String address, String name) throws Exception {
    try (HttpClient client = HttpClient.newHttpClient()) {
      String id = tab.value("fetch('../bill-files').then((answer) => answer.json()).then((files) => files.find(({ name }) => name === "
          + Browser.quoted(name) + ").id)").asText();
      HttpRequest asked = HttpRequest.newBuilder(URI.create(address + "/bill-files/" + id)).header("Accept", "application/pdf").build();
      HttpResponse<String> answer = client.send(asked, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
      assertEquals(List.of("application/pdf"), answer.headers().allValues("Content-Type"));
      return answer.body();
    }
  }

  private Browser.Tab.Thing thing(String name, String role) {
    return Browser.until(() -> tab.page().find(name, role), "there is no " + role + " '" + name + "'");
  }
}
