package cloud.debraighter.hexagon.generator;

import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Pattern;

/** One Java file. The body names types, and the imports follow from them. */
final class Source {
  private static final Map<String, String> KNOWN = new TreeMap<>();

  static {
    know("java.math", "BigDecimal");
    know("java.sql", "ResultSet", "SQLException");
    know("java.util", "ArrayList", "Comparator", "HashMap", "LinkedHashMap", "List", "Map", "NoSuchElementException", "Objects", "Optional", "Set", "UUID", "Arrays");
    know("java.util.concurrent", "ConcurrentHashMap", "CopyOnWriteArrayList");
    know("java.util.function", "Consumer", "BiConsumer");
    know("java.util.stream", "Collectors");
    know("javax.sql", "DataSource");
    know("com.fasterxml.jackson.annotation", "JsonIgnoreProperties", "JsonValue", "JsonCreator", "JsonInclude", "JsonProperty");
    know("jakarta.servlet.http", "HttpServletRequest", "HttpServletResponse");
    know("jakarta.validation", "ConstraintViolation", "ConstraintViolationException", "Valid", "Validator");
    know("jakarta.validation.constraints", "DecimalMax", "DecimalMin", "Email", "Max", "Min", "NotNull", "Pattern", "Size");
    know("org.slf4j", "Logger", "LoggerFactory");
    know("org.springframework.boot", "SpringApplication");
    know("org.springframework.boot.autoconfigure", "SpringBootApplication");
    know("org.springframework.boot.jackson.autoconfigure", "JsonMapperBuilderCustomizer");
    know("org.springframework.context.annotation", "Bean", "Configuration", "Fallback");
    know("org.springframework.core", "MethodParameter");
    know("org.springframework.core.io", "ClassPathResource");
    know("org.springframework.dao", "DataIntegrityViolationException");
    know("org.springframework.format", "FormatterRegistry");
    know("org.springframework.http", "HttpHeaders", "HttpStatus", "HttpStatusCode", "ProblemDetail", "ResponseEntity");
    know("org.springframework.http.converter", "HttpMessageNotReadableException");
    know("org.springframework.jdbc.core.simple", "JdbcClient");
    know("org.springframework.jdbc.datasource.init", "DataSourceInitializer", "ResourceDatabasePopulator");
    know("org.springframework.stereotype", "Component", "Repository", "Service");
    know("org.springframework.web.bind", "MethodArgumentNotValidException");
    know("org.springframework.web.bind.annotation", "DeleteMapping", "ExceptionHandler", "GetMapping", "PathVariable",
        "PostMapping", "PutMapping", "RequestBody", "RequestMapping", "RequestParam", "ResponseStatus",
        "RestController", "RestControllerAdvice");
    know("org.springframework.web.context.request", "WebRequest");
    know("org.springframework.web.method", "HandlerMethod");
    know("org.springframework.web.server", "ResponseStatusException");
    know("org.springframework.web.servlet", "HandlerInterceptor");
    know("org.springframework.web.servlet.config.annotation", "InterceptorRegistry", "WebMvcConfigurer");
    know("org.springframework.web.servlet.mvc.method.annotation", "ResponseEntityExceptionHandler");
    know("tools.jackson.core", "StreamWriteFeature");
    know("tools.jackson.databind", "DatabindException", "DeserializationFeature", "MapperFeature");
    know("tools.jackson.databind.cfg", "CoercionAction", "CoercionInputShape");
    know("tools.jackson.databind.exc", "UnrecognizedPropertyException");
    know("tools.jackson.databind.json", "JsonMapper");
    know("tools.jackson.databind.type", "LogicalType");
  }

  private static void know(String packageName, String... types) {
    for (String type : types) KNOWN.put(type, packageName);
  }

  static boolean knows(String type) {
    return KNOWN.containsKey(type);
  }

  private Source() {}

  /**
   * @param own the types of the application by name, with their packages. They win over the known ones.
   */
  static String file(String header, String packageName, Map<String, String> own, String body) {
    TreeSet<String> imports = new TreeSet<>();
    // Text in quotes and comments names no types.
    String code = body.replaceAll("(?s)\"\"\".*?\"\"\"|/\\*.*?\\*/", "").replaceAll("\"(\\\\.|[^\"\\\\])*\"|//.*", "");
    Map<String, String> types = new TreeMap<>(KNOWN);
    types.putAll(own);
    types.forEach((type, from) -> {
      if (!from.equals(packageName) && Pattern.compile("(?<![\\w.])" + type + "\\b").matcher(code).find()) {
        imports.add("import " + from + "." + type + ";\n");
      }
    });
    return header + "package " + packageName + ";\n\n" + String.join("", imports) + (imports.isEmpty() ? "" : "\n")
        + body.strip() + "\n";
  }
}
