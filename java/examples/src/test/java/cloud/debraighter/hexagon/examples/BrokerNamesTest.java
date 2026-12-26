package cloud.debraighter.hexagon.examples;

import static org.junit.jupiter.api.Assertions.assertEquals;

import cloud.debraighter.hexagon.nats.Names;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/** The names at the broker are the same in every build, so an application may change its build and go on where it was. */
class BrokerNamesTest {
  private static final Path NAMES = Path.of("../../conformance/messages/names.json");

  @Test
  void everyBuildNamesAReceiverAlike() throws IOException {
    for (JsonNode one : new ObjectMapper().readTree(NAMES.toFile()).path("consumers")) {
      assertEquals(one.path("name").asText(), Names.consumer(one.path("application").asText(), one.path("subscription").asText()));
    }
  }

  @Test
  void everyBuildTakesTheSameAddresses() throws IOException {
    for (JsonNode one : new ObjectMapper().readTree(NAMES.toFile()).path("addresses")) {
      String address = one.path("address").asText();
      assertEquals(one.path("carried").asBoolean(), Names.problemOf(address) == null, address);
    }
  }
}
