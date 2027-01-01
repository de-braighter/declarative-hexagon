package cloud.debraighter.hexagon.spring;

import cloud.debraighter.hexagon.Aspect;
import cloud.debraighter.hexagon.Person;
import cloud.debraighter.hexagon.Registry;
import cloud.debraighter.hexagon.Today;
import cloud.debraighter.hexagon.Weaver;
import cloud.debraighter.hexagon.approval.ApprovalDelegate;
import cloud.debraighter.hexagon.crud.CrudDelegate;
import cloud.debraighter.hexagon.documents.DeclaredDocuments;
import cloud.debraighter.hexagon.messages.Broker;
import cloud.debraighter.hexagon.messages.InMemoryBroker;
import cloud.debraighter.hexagon.messages.MessageDelegate;
import cloud.debraighter.hexagon.rest.RestDelegate;
import cloud.debraighter.hexagon.rest.RestEndpoint;
import cloud.debraighter.hexagon.sql.SqlStoreDelegate;
import cloud.debraighter.hexagon.ui.UiPages;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.Principal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import javax.sql.DataSource;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.event.ContextClosedEvent;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.web.HttpRequestHandler;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.servlet.handler.SimpleUrlHandlerMapping;
import org.springframework.web.util.UriUtils;

/**
 * Weaves the file named by the property hexagon.weave. Every aspect on the classpath is set up. Beans of
 * type {@link Aspect} add the hooks and parts of the application, and replace a default that has the
 * same name.
 */
@AutoConfiguration(afterName = "org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration")
public class HexagonAutoConfiguration {
  /** The defaults come first, so that whatever the application registers wins. */
  private static final int DEFAULTS = Ordered.HIGHEST_PRECEDENCE;

  @Bean
  @ConditionalOnMissingBean
  WovenResources wovenResources(
      @Value("${hexagon.weave:weave.yaml}") String weaveFile, @Value("${hexagon.time-zone:UTC}") String timeZone,
      ObjectProvider<Aspect> aspects, ConfigurableApplicationContext context) throws IOException {
    Registry registry = new Registry().today(Today.of(Map.of(Today.TIME_ZONE, timeZone)));
    aspects.orderedStream().forEach(registry::with);
    Weaver.Application application =
        Weaver.application(Path.of(weaveFile), registry);
    // The stores are still there then, so an action that is under way comes to its end. A child context may end before.
    context.addApplicationListener((ContextClosedEvent closed) -> {
      if (closed.getApplicationContext() == context) application.stopDueActions();
    });
    // Better no start than an application that seems to have a door, and nothing stands there.
    if (!application.doors().isEmpty()) {
      application.close();
      throw new IllegalStateException("The starter does not serve a door such as " + application.doors().getFirst().paths() + " yet");
    }
    return new WovenResources(application.resources(), application.files(), application.signIn(), application.hidden());
  }

  @Configuration(proxyBeanMethods = false)
  @ConditionalOnClass(CrudDelegate.class)
  static class Crud {
    @Bean
    @Order(DEFAULTS)
    Aspect crudAspect() {
      return CrudDelegate.aspect();
    }
  }

  @Configuration(proxyBeanMethods = false)
  @ConditionalOnClass(ApprovalDelegate.class)
  static class Approval {
    @Bean
    @Order(DEFAULTS)
    Aspect approvalAspect() {
      return ApprovalDelegate.aspect();
    }
  }

  @Configuration(proxyBeanMethods = false)
  @ConditionalOnClass(SqlStoreDelegate.class)
  @ConditionalOnBean(DataSource.class)
  static class Sql {
    @Bean
    @Order(DEFAULTS)
    Aspect sqlAspect(DataSource dataSource) {
      return SqlStoreDelegate.aspect(dataSource);
    }
  }

  @Configuration(proxyBeanMethods = false)
  @ConditionalOnClass(UiPages.class)
  static class Ui {
    @Bean
    @Order(DEFAULTS)
    Aspect uiAspect() {
      return UiPages.aspect();
    }
  }

  @Configuration(proxyBeanMethods = false)
  @ConditionalOnClass(DeclaredDocuments.class)
  static class Documents {
    @Bean
    @Order(DEFAULTS)
    Aspect documentsAspect() {
      return new DeclaredDocuments().aspect();
    }
  }

  @Configuration(proxyBeanMethods = false)
  @ConditionalOnClass(MessageDelegate.class)
  static class Messages {
    @Bean
    @ConditionalOnMissingBean
    Broker broker() {
      LoggerFactory.getLogger(HexagonAutoConfiguration.class)
          .warn("Messages stay inside this process. Define a bean of type Broker to reach other applications.");
      return new InMemoryBroker();
    }

    @Bean
    @Order(DEFAULTS)
    Aspect messagesAspect(Broker broker) {
      return MessageDelegate.aspect(broker);
    }
  }

  @Configuration(proxyBeanMethods = false)
  @ConditionalOnClass({RestDelegate.class, SimpleUrlHandlerMapping.class})
  @ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
  static class Rest {
    @Bean
    @Order(DEFAULTS)
    Aspect restAspect() {
      return RestDelegate.aspect();
    }

    /**
     * The security of the application decides who somebody is, for example Spring Security. The property
     * confirms that it does, because without it nobody would ever be signed in.
     */
    @Bean
    @Order(DEFAULTS)
    @ConditionalOnBooleanProperty("hexagon.person-from-servlet")
    Aspect signInAspect() {
      return registry -> registry.signIn(request -> person(
          ((ServletRequestAttributes) RequestContextHolder.currentRequestAttributes()).getRequest()));
    }

    private static Person person(HttpServletRequest request) {
      Principal principal = request.getUserPrincipal();
      if (principal == null) return null;
      return new Person() {
        @Override
        public String name() {
          return principal.getName();
        }

        @Override
        public boolean has(String role) {
          return request.isUserInRole(role);
        }
      };
    }

    /** Controllers of the application come first. */
    @Bean
    SimpleUrlHandlerMapping wovenMapping(WovenResources resources,
        @Value("${hexagon.max-request-bytes:" + RestEndpoint.DEFAULT_MAX_REQUEST_BYTES + "}") int maxRequestBytes) {
      RestEndpoint endpoint = new RestEndpoint(new Weaver.Application(resources.byPath(), resources.files(), resources.signIn(), Map.of(), resources.hidden(), List.of()), maxRequestBytes);
      HttpRequestHandler handler = (request, response) -> answer(endpoint, maxRequestBytes, request, response);
      Map<String, Object> mappings = new HashMap<>();
      resources.byPath().forEach((path, woven) -> {
        if (woven.adapter() == null) return;
        for (String below : new String[] {"", "/*", "/*/*"}) mappings.put(path + below, handler);
      });
      resources.files().keySet().forEach(path -> {
        mappings.put(path, handler);
        if (path.endsWith("/")) mappings.put(path.substring(0, path.length() - 1), handler);
      });
      return new SimpleUrlHandlerMapping(mappings, 10);
    }

    private static void answer(RestEndpoint endpoint, int maxRequestBytes, HttpServletRequest request, HttpServletResponse response)
        throws IOException {
      String path = UriUtils.decode(
          request.getRequestURI().substring(request.getContextPath().length()), StandardCharsets.UTF_8);
      Map<String, String> headers = new HashMap<>();
      request.getHeaderNames().asIterator().forEachRemaining(name -> headers.put(name.toLowerCase(), request.getHeader(name)));
      RestEndpoint.Answer answer = endpoint.handle(new RestEndpoint.Request(
          request.getMethod(), path, request.getQueryString(), headers, request.getInputStream().readNBytes(maxRequestBytes + 1)));
      response.setStatus(answer.status());
      answer.headers().forEach(response::setHeader);
      if (answer.body() != null) {
        response.setContentType(answer.contentType());
        response.getOutputStream().write(answer.body());
      }
    }
  }
}
