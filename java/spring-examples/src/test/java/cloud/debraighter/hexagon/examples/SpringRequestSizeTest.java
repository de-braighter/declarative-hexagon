package cloud.debraighter.hexagon.examples;

import static org.junit.jupiter.api.Assertions.assertEquals;

import cloud.debraighter.hexagon.messages.InMemoryBroker;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Path;
import java.util.Base64;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.context.annotation.Configuration;

/** The slim application takes a request of the size that its property names, and none that is a byte larger. */
class SpringRequestSizeTest {
  private static final String PRODUCT = "{\"name\":\"Lamp\"}";

  @Configuration
  @EnableAutoConfiguration
  static class Catalog {}

  @Test
  void takesAsManyBytesAsThePropertySays() throws Exception {
    try (var application = SpringApplications.slim(Catalog.class, Path.of("../../example/masterdata/catalog/weave.yaml"),
        new InMemoryBroker(), SpringApplications.memory(), "--hexagon.max-request-bytes=" + PRODUCT.length())) {
      URI products = SpringApplications.uri(application).resolve("/products");
      assertEquals(201, create(products, PRODUCT));
      assertEquals(413, create(products, PRODUCT + " "));
    }
  }

  @Test
  void takesAFileThatIsLargerThanAnyOtherRequest() throws Exception {
    try (var application = SpringApplications.slim(Catalog.class, Path.of("../../conformance/sql/fixtures/files/weave.yaml"),
        new InMemoryBroker(), SpringApplications.memory())) {
      URI address = SpringApplications.uri(application);
      String content = Base64.getEncoder().encodeToString(new byte[3 << 20]);
      // The bill is missing, which the application says once it has read the whole file.
      String file = "{\"bill\":\"none\",\"type\":\"image/png\",\"content\":\"" + content + "\"}";
      assertEquals(422, create(address.resolve("/bill-files"), file));
      assertEquals(413, create(address.resolve("/bills"), "{\"customer\":\"" + content + "\"}"));
    }
  }

  private static int create(URI products, String body) throws IOException, InterruptedException {
    return HttpClient.newHttpClient().send(HttpRequest.newBuilder(products).header("Content-Type", "application/json")
        .POST(HttpRequest.BodyPublishers.ofString(body)).build(), HttpResponse.BodyHandlers.discarding()).statusCode();
  }
}
