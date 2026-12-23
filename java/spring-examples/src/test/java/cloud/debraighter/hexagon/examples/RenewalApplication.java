package cloud.debraighter.hexagon.examples;

import cloud.debraighter.hexagon.Registry;
import cloud.debraighter.hexagon.Aspect;
import cloud.debraighter.hexagon.Weaver;
import cloud.debraighter.hexagon.crud.CrudDelegate;
import cloud.debraighter.hexagon.generator.Generator;
import cloud.debraighter.hexagon.rest.RestDelegate;
import cloud.debraighter.hexagon.rest.Server;
import cloud.debraighter.hexagon.spring.HexagonAutoConfiguration;
import cloud.debraighter.hexagon.sql.SqlStoreDelegate;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.File;
import java.io.StringWriter;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import javax.tools.ToolProvider;
import org.h2.jdbcx.JdbcDataSource;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.support.GenericApplicationContext;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** Start either the runtime or a generated Spring application from the same Weave file. */
record RenewalApplication(Http http, AutoCloseable stop) implements AutoCloseable {
  static Registry registry(String database) {
    JdbcDataSource data = new JdbcDataSource();
    data.setURL(database);
    data.setUser("sa");
    return new Registry(RestDelegate.aspect(), CrudDelegate.aspect(), SqlStoreDelegate.aspect(data));
  }

  static RenewalApplication start(String mode, Path weave, String database, Path target) throws Exception {
    return start(mode, weave, database, target, false);
  }

  static RenewalApplication start(String mode, Path weave, String database, Path target, boolean mutationHook) throws Exception {
    if (mode.equals("runtime")) {
      Registry registry = registry(database);
      if (mutationHook) registerMutation(registry);
      var server = new Server(0, Weaver.weave(weave, registry));
      return new RenewalApplication(new Http(server.uri()), server);
    }

    boolean slim = mode.equals("slim");
    String packageName = "org.example.renewal." + target.getFileName().toString().replace("-", "");
    Generator.generate(slim, weave, packageName, target);
    Path generated = target.resolve("src/generated");
    Path classes = Files.createDirectory(target.resolve("classes"));
    StringWriter messages = new StringWriter();
    var compiler = ToolProvider.getSystemJavaCompiler();
    // Compile against third-party libraries alone. The generated sources need no Hexagon classes.
    String classpath = Arrays.stream(System.getProperty("java.class.path").split(java.util.regex.Pattern.quote(File.pathSeparator)))
        .filter(entry -> entry.endsWith(".jar") && !Path.of(entry).getFileName().toString().startsWith("hexagon-"))
        .collect(Collectors.joining(File.pathSeparator));
    try (var sources = Files.walk(generated.resolve("java"));
        var manager = compiler.getStandardFileManager(null, null, null)) {
      var paths = new ArrayList<>(sources.filter(path -> path.toString().endsWith(".java")).toList());
      if (mutationHook && !slim) paths.add(writeMutationHook(target, packageName));
      var units = manager.getJavaFileObjectsFromPaths(paths);
      var options = List.of("--release", "21", "-classpath", classpath, "-d", classes.toString(), "-proc:none");
      assertTrue(compiler.getTask(messages, manager, null, options, null, units).call(), messages::toString);
    }
    if (!slim) assertTrue(!Files.readString(target.resolve("pom.xml")).contains("cloud.debraighter"));

    var loader = new URLClassLoader(new URL[] {classes.toUri().toURL(), generated.resolve("resources").toUri().toURL()},
        RenewalApplication.class.getClassLoader());
    Thread thread = Thread.currentThread();
    ClassLoader parent = thread.getContextClassLoader();
    thread.setContextClassLoader(loader);
    try {
      String name = target.getFileName().toString().replace("-", "");
      Class<?> app = loader.loadClass(packageName + "." + Character.toUpperCase(name.charAt(0)) + name.substring(1) + "Application");
      var builder = new SpringApplicationBuilder(app).logStartupInfo(false).properties("spring.main.banner-mode=off");
      if (mutationHook && slim) {
        builder.initializers(context -> ((GenericApplicationContext) context)
            .registerBean(Aspect.class, () -> RenewalApplication::registerMutation));
      }
      var context = builder.run("--server.port=0", "--spring.datasource.url=" + database, "--spring.datasource.username=sa",
          slim ? "--hexagon.weave=" + weave.toAbsolutePath()
              : "--spring.autoconfigure.exclude=" + HexagonAutoConfiguration.class.getName());
      return new RenewalApplication(new Http(SpringApplications.uri(context)), () -> {
        try {
          context.close();
        } finally {
          thread.setContextClassLoader(parent);
          loader.close();
        }
      });
    } catch (Exception error) {
      thread.setContextClassLoader(parent);
      loader.close();
      throw error;
    }
  }

  private static void registerMutation(Registry registry) {
    registry.hook("normalizeProposal", ObjectNode.class, ObjectNode.class, call -> {
      ObjectNode proposal = call.input();
      if (proposal.path("title").asText().equals("change-approved")) proposal.put("months", 60);
      else if (proposal.path("title").asText().equals("change-output")) proposal.put("priceCapCents", 1);
      else proposal.put("title", "Normalized");
    });
  }

  private static Path writeMutationHook(Path target, String packageName) throws Exception {
    return Files.writeString(target.resolve("Mutation.java"), """
        package %s.contracts;
        @org.springframework.stereotype.Component
        final class Mutation implements NormalizeProposal {
          public Contract apply(Contract item) {
            boolean changeApproved = item.title().equals("change-approved");
            boolean changeOutput = item.title().equals("change-output");
            return new Contract(item.id(), changeApproved || changeOutput ? item.title() : "Normalized",
                changeApproved ? 60L : item.months(), item.score(), item.overdueDays(), item.years(),
                item.listCents(), item.costCents(), item.signed(),
                item.agreedNetCents(), changeOutput ? 1L : item.priceCapCents(),
                item.discountPct(), item.decision(), item.activated());
          }
        }
        """.formatted(packageName));
  }

  @Override
  public void close() throws Exception {
    stop.close();
  }
}
