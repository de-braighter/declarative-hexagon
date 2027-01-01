package cloud.debraighter.hexagon.examples;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cloud.debraighter.hexagon.messages.InMemoryBroker;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Configuration;

/** The slim application does what is due when it starts, and looks no more when its context ends. */
class SpringDueTest {
  private static final Path WEAVE = Path.of("../../conformance/http/fixtures/due/weave.yaml");

  @Configuration
  @EnableAutoConfiguration
  static class Bills {}

  @Test
  void doesWhatIsDueAndEndsWithTheContext() throws Exception {
    String database = SpringApplications.memory() + ";DB_CLOSE_DELAY=-1";
    try (ConfigurableApplicationContext application = start(database)) {
      String made = send(application, "POST", "{\"note\":\"a\",\"until\":\"2000-01-01\",\"held\":false}");
      assertTrue(made.contains("\"status\":\"open\""), made);
      assertEquals(1, lookingThreads());
    }
    assertEquals(0, lookingThreads());
    try (ConfigurableApplicationContext application = start(database)) {
      String offers = send(application, "GET", "");
      assertTrue(offers.contains("\"status\":\"expired\""), offers);
    }
  }

  private static ConfigurableApplicationContext start(String database) {
    return SpringApplications.slim(Bills.class, WEAVE, new InMemoryBroker(), database, "--hexagon.time-zone=Europe/Zurich");
  }

  private static long lookingThreads() {
    return Thread.getAllStackTraces().keySet().stream().filter(thread -> thread.getName().equals("due actions")).count();
  }

  private static String send(ConfigurableApplicationContext application, String method, String body) throws Exception {
    URI offers = SpringApplications.uri(application).resolve("/offers");
    return HttpClient.newHttpClient().send(HttpRequest.newBuilder(offers).header("Content-Type", "application/json")
        .method(method, HttpRequest.BodyPublishers.ofString(body)).build(), HttpResponse.BodyHandlers.ofString()).body();
  }
}
