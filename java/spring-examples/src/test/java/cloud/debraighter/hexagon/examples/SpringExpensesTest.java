package cloud.debraighter.hexagon.examples;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cloud.debraighter.hexagon.Aspect;
import cloud.debraighter.hexagon.messages.InMemoryBroker;
import jakarta.servlet.Filter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import java.net.URI;
import java.nio.file.Path;
import java.security.Principal;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** The slim application asks the servlet interface who somebody is. A filter stands in for Spring Security. */
class SpringExpensesTest extends ExpensesSuite {
  private ConfigurableApplicationContext application;

  @Configuration
  @EnableAutoConfiguration
  static class Expenses {
    @Bean
    Aspect witnessAspect() {
      return witness();
    }

    @Bean
    Filter security() {
      return (request, response, chain) -> chain.doFilter(new Known((HttpServletRequest) request), response);
    }
  }

  private static final class Known extends HttpServletRequestWrapper {
    Known(HttpServletRequest request) {
      super(request);
    }

    @Override
    public Principal getUserPrincipal() {
      String name = getHeader("X-Test-Person");
      return name == null ? null : () -> name;
    }

    @Override
    public boolean isUserInRole(String role) {
      return Set.of("Sam STAFF", "Lea LEAD", "Fay FINANCE", "Kim FINANCE", "Kim LEAD")
          .contains(getHeader("X-Test-Person") + " " + role);
    }
  }

  @Override
  URI start(Path weave) {
    application = SpringApplications.slim(Expenses.class, weave, new InMemoryBroker(), SpringApplications.memory(), "--hexagon.person-from-servlet=true");
    return SpringApplications.uri(application);
  }

  @Override
  void stop() {
    application.close();
  }

  @Override
  String[] as(String person) {
    return new String[] {"X-Test-Person", person};
  }

  @Test
  void withoutTheConfirmationItDoesNotStart() {
    Throwable error = assertThrows(RuntimeException.class,
        () -> SpringApplications.slim(Expenses.class, EXPENSES.resolve("weave.yaml"), new InMemoryBroker()));
    while (error.getCause() != null) error = error.getCause();
    assertTrue(error.getMessage().contains("the application has no sign-in"), error::getMessage);
  }
}
