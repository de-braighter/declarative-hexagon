package cloud.debraighter.hexagon.examples;

import cloud.debraighter.hexagon.messages.Broker;
import cloud.debraighter.hexagon.messages.InMemoryBroker;
import cloud.debraighter.hexagon.spring.HexagonAutoConfiguration;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.lang.reflect.Proxy;
import java.net.URI;
import java.nio.file.Path;
import java.util.UUID;
import java.util.stream.Stream;
import java.util.function.Consumer;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.support.GenericApplicationContext;
import tools.jackson.databind.json.JsonMapper;

/** Starts generated applications, each on a free port, with a database of its own and the broker of the test. */
final class SpringApplications {
  private SpringApplications() {}

  static URI uri(ConfigurableApplicationContext application) {
    return URI.create("http://localhost:" + application.getEnvironment().getProperty("local.server.port"));
  }

  static ConfigurableApplicationContext slim(Class<?> application, Path weave, InMemoryBroker broker) {
    return slim(application, weave, broker, memory());
  }

  static ConfigurableApplicationContext slim(Class<?> application, Path weave, InMemoryBroker broker, String database, String... more) {
    return builder(application)
        .initializers(context -> ((GenericApplicationContext) context).registerBean(Broker.class, () -> broker))
        .run(Stream.concat(Stream.of("--hexagon.weave=" + weave, "--server.port=0", "--spring.datasource.url=" + database), Stream.of(more)).toArray(String[]::new));
  }

  /** @param brokerType the interface that was generated for the application, or null */
  static ConfigurableApplicationContext readable(Class<?> application, Class<?> brokerType, InMemoryBroker broker) {
    SpringApplicationBuilder builder = builder(application);
    if (brokerType != null) {
      builder.initializers(context -> register((GenericApplicationContext) context, brokerType, broker));
    }
    // The starter is on the classpath of these tests for the slim applications. This one does without.
    return builder.run("--spring.autoconfigure.exclude=" + HexagonAutoConfiguration.class.getName(), "--server.port=0", "--spring.datasource.url=" + memory());
  }

  private static SpringApplicationBuilder builder(Class<?> application) {
    return new SpringApplicationBuilder(application).logStartupInfo(false).properties("spring.main.banner-mode=off");
  }

  /** A new database in memory. */
  static String memory() {
    return "jdbc:h2:mem:" + UUID.randomUUID();
  }

  /** Every application has a broker interface of its own. This is the adapter an application would write for Kafka. */
  private static <T> void register(GenericApplicationContext context, Class<T> brokerType, InMemoryBroker broker) {
    context.registerBean(brokerType, () -> brokerType.cast(Proxy.newProxyInstance(
        brokerType.getClassLoader(), new Class<?>[] {brokerType}, (proxy, method, arguments) -> {
          JsonMapper json = context.getBean(JsonMapper.class);
          return switch (method.getName()) {
            case "publish" -> {
              broker.publish((String) arguments[0],
                  (ObjectNode) new ObjectMapper().readTree(json.writeValueAsString(arguments[1])));
              yield null;
            }
            case "subscribe" -> {
              @SuppressWarnings("unchecked") Consumer<Object> handler = (Consumer<Object>) arguments[2];
              broker.subscribe((String) arguments[0],
                  payload -> handler.accept(json.readValue(payload.toString(), (Class<?>) arguments[1])));
              yield null;
            }
            default -> brokerType.getSimpleName();
          };
        })));
  }
}
