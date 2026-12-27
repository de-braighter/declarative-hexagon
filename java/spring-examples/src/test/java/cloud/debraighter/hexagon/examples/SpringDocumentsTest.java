package cloud.debraighter.hexagon.examples;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cloud.debraighter.hexagon.messages.InMemoryBroker;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Path;
import java.util.Locale;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.context.annotation.Configuration;

/** A Spring application with the module of documents serves the documents of its weave file, without a bean of its own. */
class SpringDocumentsTest {
  private static final String INVOICE =
      "{\"number\":\"R-1\",\"date\":\"2026-12-27\",\"customer\":\"Ada <b>\",\"total\":1234.5}";

  @Configuration
  @EnableAutoConfiguration
  static class Invoices {}

  @Test
  void servesTheDocumentOfAnItemAsAPage() throws Exception {
    try (var application = SpringApplications.slim(Invoices.class, Path.of("../../example/invoices/weave.yaml"),
        new InMemoryBroker(), SpringApplications.memory())) {
      URI invoices = SpringApplications.uri(application).resolve("/invoices");
      HttpResponse<String> created = send(HttpRequest.newBuilder(invoices).header("Content-Type", "application/json")
          .POST(HttpRequest.BodyPublishers.ofString(INVOICE)));
      assertEquals(201, created.statusCode(), created.body());
      URI invoice = URI.create(invoices + "/" + new ObjectMapper().readTree(created.body()).get("id").asText());
      HttpResponse<String> page = send(HttpRequest.newBuilder(invoice).header("Accept", "text/html"));
      // The container writes the type without the space.
      assertEquals("text/html;charset=utf-8", page.headers().firstValue("Content-Type").orElseThrow().toLowerCase(Locale.ROOT));
      assertTrue(page.body().contains("Invoice R-1") && page.body().contains("Ada &lt;b&gt;"), page.body());
    }
  }

  private static HttpResponse<String> send(HttpRequest.Builder request) throws IOException, InterruptedException {
    return HttpClient.newHttpClient().send(request.build(), HttpResponse.BodyHandlers.ofString());
  }
}
