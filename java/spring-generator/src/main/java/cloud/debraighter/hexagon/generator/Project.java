package cloud.debraighter.hexagon.generator;

import cloud.debraighter.hexagon.Declarations;
import cloud.debraighter.hexagon.Registry;
import java.nio.file.Path;

/** The build file and the configuration of a new application. It gets the aspects it uses and no others. */
record Project(Declarations declarations, boolean slim, String packageName, String application) {
  private static final String SPRING_BOOT = "4.2.1";
  private static final String OWN_VERSION = "0.2.10-SNAPSHOT";

  String pom() {
    StringBuilder dependencies = new StringBuilder();
    boolean http = Generator.http(declarations);
    boolean messages = Generator.messages(declarations);
    boolean sql = Generator.sql(declarations);
    if (http) dependency(dependencies, "org.springframework.boot", "spring-boot-starter-webmvc", null, null);
    if (sql) {
      dependency(dependencies, "org.springframework.boot", "spring-boot-starter-jdbc", null, null);
      dependency(dependencies, "com.h2database", "h2", null, "runtime");
    }
    if (slim) {
      own(dependencies, "spring-boot-starter");
      if (http) own(dependencies, "rest");
      if (messages) own(dependencies, "messages");
      var resources = declarations.resources().values();
      if (resources.stream().anyMatch(r -> r.delegates().usecase().equals(Registry.CRUD)
          && r.operations().stream().anyMatch(o -> !o.action))) own(dependencies, "crud");
      if (resources.stream().anyMatch(r -> !r.actions().isEmpty())) own(dependencies, "approval");
      if (sql) own(dependencies, "sql");
      if (declarations.ui() != null) own(dependencies, "ui");
    } else {
      dependency(dependencies, "org.springframework.boot", "spring-boot-starter-validation", null, null);
      dependency(dependencies, "org.springframework.boot", "spring-boot-starter-jackson", null, null);
      if (declarations.resources().values().stream().flatMap(r -> r.ruleBindings().values().stream())
          .anyMatch(binding -> binding.usesJsonLogic())) {
        dependencies.append("""
                <dependency>
                  <groupId>io.github.jamsesso</groupId>
                  <artifactId>json-logic-java</artifactId>
                  <version>1.1.0</version>
                  <exclusions>
                    <exclusion>
                      <groupId>com.google.code.gson</groupId>
                      <artifactId>gson</artifactId>
                    </exclusion>
                  </exclusions>
                </dependency>
            """);
        dependency(dependencies, "com.google.code.gson", "gson", "2.14.0", null);
      }
    }
    int dot = packageName.lastIndexOf('.');
    return """
        <?xml version="1.0" encoding="UTF-8"?>
        <project xmlns="http://maven.apache.org/POM/4.0.0"
                 xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
                 xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 http://maven.apache.org/xsd/maven-4.0.0.xsd">
          <modelVersion>4.0.0</modelVersion>
          <parent>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-parent</artifactId>
            <version>%s</version>
            <relativePath/>
          </parent>
          <groupId>%s</groupId>
          <artifactId>%s</artifactId>
          <version>0.1.0-SNAPSHOT</version>

          <properties>
            <java.version>21</java.version>
          </properties>

          <dependencies>
        %s  </dependencies>

          <build>
            <plugins>
              <plugin>
                <groupId>org.springframework.boot</groupId>
                <artifactId>spring-boot-maven-plugin</artifactId>
              </plugin>
              <plugin>
                <!-- src/generated belongs to the generator, src/main to you. -->
                <groupId>org.codehaus.mojo</groupId>
                <artifactId>build-helper-maven-plugin</artifactId>
                <executions>
                  <execution>
                    <id>generated-sources</id>
                    <goals><goal>add-source</goal></goals>
                    <configuration><sources><source>src/generated/java</source></sources></configuration>
                  </execution>
                  <execution>
                    <id>generated-resources</id>
                    <goals><goal>add-resource</goal></goals>
                    <configuration><resources><resource><directory>src/generated/resources</directory></resource></resources></configuration>
                  </execution>
                </executions>
              </plugin>
            </plugins>
          </build>
        </project>
        """.formatted(SPRING_BOOT, dot < 0 ? packageName : packageName.substring(0, dot),
            packageName.substring(dot + 1), dependencies);
  }

  String configuration(Path weaveFile) {
    String name = packageName.substring(packageName.lastIndexOf('.') + 1);
    return "spring:\n  application:\n    name: " + name + "\n"
        + (Generator.sql(declarations) ? "  datasource:\n    url: jdbc:h2:mem:" + name + "\n" : "")
        + (Generator.http(declarations)
            ? "  servlet:\n    multipart:\n      enabled: false # the contract speaks JSON only\n" : "")
        + (slim ? "\n# Relative to the directory in which the application is started.\nhexagon:\n  weave: "
            + weaveFile.toString().replace('\\', '/') + "\n" : "");
  }

  private static void own(StringBuilder dependencies, String module) {
    dependency(dependencies, "cloud.debraighter", "hexagon-" + module, OWN_VERSION, null);
  }

  private static void dependency(StringBuilder dependencies, String group, String artifact, String version, String scope) {
    dependencies.append("    <dependency>\n      <groupId>").append(group)
        .append("</groupId>\n      <artifactId>").append(artifact).append("</artifactId>\n");
    if (version != null) dependencies.append("      <version>").append(version).append("</version>\n");
    if (scope != null) dependencies.append("      <scope>").append(scope).append("</scope>\n");
    dependencies.append("    </dependency>\n");
  }
}
