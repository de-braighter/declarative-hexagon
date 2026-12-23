package cloud.debraighter.hexagon.examples;

import cloud.debraighter.hexagon.Aspect;
import cloud.debraighter.hexagon.messages.InMemoryBroker;
import java.net.URI;
import java.nio.file.Path;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The slim application protects a task in the same way. */
class SpringTasksTest extends TasksSuite {
  private ConfigurableApplicationContext application;

  @Configuration
  @EnableAutoConfiguration
  static class Tasks {
    @Bean
    Aspect meetingAspect() {
      return meeting();
    }
  }

  @Override
  URI start(Path weave) {
    application = SpringApplications.slim(Tasks.class, weave, new InMemoryBroker());
    return SpringApplications.uri(application);
  }

  @Override
  void stop() {
    application.close();
  }
}
