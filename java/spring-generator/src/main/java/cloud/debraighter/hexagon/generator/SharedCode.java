package cloud.debraighter.hexagon.generator;

import java.util.List;
import java.util.stream.Collectors;

/** What an application needs once, whatever its resources are. */
final class SharedCode {
  private SharedCode() {}

  static final String PAGE = """
      /** One page of items, and how many there are on all pages. */
      public record Page<T>(List<T> items, long total) {}
      """;

  static final String SCHEMA = """
      /** Creates the tables. A real application would use migrations. */
      @Configuration(proxyBeanMethods = false)
      class Schema {
        @Bean
        DataSourceInitializer createTables(DataSource dataSource) {
          DataSourceInitializer initializer = new DataSourceInitializer();
          initializer.setDataSource(dataSource);
          initializer.setDatabasePopulator(new ResourceDatabasePopulator(new ClassPathResource("schema.sql", Schema.class)));
          return initializer;
        }
      }
      """;

  static final String JSON = """
      /** Reads JSON as strictly as the contract is written, and leaves out what is not there. */
      @Configuration(proxyBeanMethods = false)
      class JsonConfiguration {
        @Bean
        JsonMapperBuilderCustomizer strictJson() {
          return json -> json
              .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
              .disable(DeserializationFeature.ACCEPT_FLOAT_AS_INT)
              .disable(MapperFeature.ALLOW_COERCION_OF_SCALARS)
              .withCoercionConfig(LogicalType.Textual, text -> text
                  .setCoercion(CoercionInputShape.Integer, CoercionAction.Fail)
                  .setCoercion(CoercionInputShape.Float, CoercionAction.Fail)
                  .setCoercion(CoercionInputShape.Boolean, CoercionAction.Fail))
              .changeDefaultPropertyInclusion(all -> all.withValueInclusion(JsonInclude.Include.NON_NULL))
              .enable(StreamWriteFeature.WRITE_BIGDECIMAL_AS_PLAIN);
        }
      }
      """;

  static final String PROBLEMS = """
      /** Turns every failure into application/problem+json. */
      @RestControllerAdvice
      class Problems extends ResponseEntityExceptionHandler {
        @Override
        protected ResponseEntity<Object> handleMethodArgumentNotValid(
            MethodArgumentNotValidException e, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
          e.getBody().setDetail(e.getFieldErrors().stream()
              .map(error -> "'" + error.getField() + "' " + error.getDefaultMessage())
              .sorted().collect(Collectors.joining("; ")));
          e.getBody().setProperty("errors", e.getFieldErrors().stream()
              .map(error -> Map.of("property", error.getField(), "message", String.valueOf(error.getDefaultMessage())))
              .sorted(Comparator.comparing(error -> error.get("property") + " " + error.get("message"))).toList());
          return super.handleMethodArgumentNotValid(e, headers, status, request);
        }

        /** Names the property that is unknown or has a value of another type. */
        @Override
        protected ResponseEntity<Object> handleHttpMessageNotReadable(
            HttpMessageNotReadableException e, HttpHeaders headers, HttpStatusCode status, WebRequest request) {
          ProblemDetail body = ProblemDetail.forStatusAndDetail(status, "Failed to read request");
          if (e.getCause() instanceof DatabindException cause && !cause.getPath().isEmpty()
              && cause.getPath().getFirst().getPropertyName() != null) {
            String property = cause.getPath().getFirst().getPropertyName();
            String message = cause instanceof UnrecognizedPropertyException ? "is not known" : "has a value that does not fit";
            body.setDetail("'" + property + "' " + message);
            body.setProperty("errors", List.of(Map.of("property", property, "message", message)));
          }
          return handleExceptionInternal(e, body, headers, status, request);
        }

        /** For example a number with more digits than the database can hold. */
        @ExceptionHandler
        ProblemDetail outOfRange(DataIntegrityViolationException e) {
          return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "A value does not fit");
        }
      }
      """;

  static String problems(boolean sql) {
    return sql ? PROBLEMS : PROBLEMS.substring(0, PROBLEMS.indexOf("\n  /** For example")) + "}\n";
  }

  /** @param enums the enums that are used as query parameters */
  static String web(List<String> enums) {
    String formatters = enums.isEmpty() ? "" : """

          @Override
          public void addFormatters(FormatterRegistry registry) {
        %s  }
        """.formatted(enums.stream()
            .map(type -> "    registry.addConverter(String.class, " + type + ".class, " + type + "::of);\n")
            .collect(Collectors.joining())).indent(0);
    return """
        /** Rejects query parameters that the contract does not have. */
        @Configuration(proxyBeanMethods = false)
        class WebConfiguration implements WebMvcConfigurer, HandlerInterceptor {
          @Override
          public void addInterceptors(InterceptorRegistry registry) {
            registry.addInterceptor(this);
          }
        """ + formatters + """

          @Override
          public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
            if (!(handler instanceof HandlerMethod method)) return true;
            Set<String> known = Arrays.stream(method.getMethodParameters())
                .map(parameter -> parameter.getParameterAnnotation(RequestParam.class))
                .filter(parameter -> parameter != null).map(RequestParam::name).collect(Collectors.toSet());
            request.getParameterMap().forEach((name, values) -> {
              if (!known.contains(name)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown query parameter '" + name + "'");
              }
              if (values.length > 1) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "'" + name + "' is given more than once");
              }
            });
            return true;
          }
        }
        """;
  }

  static final String BROKER = """
      /** What the application needs from a message broker. A bean of this type connects it to a real one. */
      public interface MessageBroker {
        /** Sends the message as JSON. */
        void publish(String channel, Object message);

        /** Calls the handler with every message on the channel, read from JSON. */
        <T> void subscribe(String channel, Class<T> type, Consumer<T> handler);
      }
      """;

  static final String IN_PROCESS_BROKER = """
      /** Keeps messages inside this process. It is used as long as there is no other broker. */
      @Component
      @Fallback
      class InProcessBroker implements MessageBroker {
        private static final Logger LOG = LoggerFactory.getLogger(InProcessBroker.class);

        private final Map<String, List<Consumer<String>>> handlers = new ConcurrentHashMap<>();
        private final JsonMapper json;

        InProcessBroker(JsonMapper json) {
          this.json = json;
        }

        @Override
        public void publish(String channel, Object message) {
          String text = json.writeValueAsString(message);
          for (Consumer<String> handler : handlers.getOrDefault(channel, List.of())) {
            try {
              handler.accept(text);
            } catch (RuntimeException e) {
              // The change of the sender is stored by now, so a receiver that fails must not fail it.
              LOG.error("A message on {} could not be handled", channel, e);
            }
          }
        }

        @Override
        public <T> void subscribe(String channel, Class<T> type, Consumer<T> handler) {
          handlers.computeIfAbsent(channel, key -> new CopyOnWriteArrayList<>())
              .add(text -> handler.accept(json.readValue(text, type)));
        }
      }
      """;
}
