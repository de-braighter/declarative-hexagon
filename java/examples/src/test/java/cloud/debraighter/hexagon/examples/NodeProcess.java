package cloud.debraighter.hexagon.examples;

import cloud.debraighter.hexagon.messages.InMemoryBroker;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Writer;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Starts the Node.js build with a weave file, so that a suite judges it over HTTP as it judges the Java build.
 * The command is {@code node}, or the one that the variable {@code HEXAGON_NODE} names.
 */
final class NodeProcess implements AutoCloseable {
  private static final Path START = Path.of("../../node/start/src/main.ts");
  private static final String LISTENING = "listening ";
  private static final long SECONDS_TO_START = 10;
  private static final long SECONDS_TO_STOP = 10;

  private final Process process;
  private final URI uri;
  private final String start;
  private final StringBuffer errors;

  private NodeProcess(Process process, String line, StringBuffer errors) {
    this.process = process;
    this.errors = errors;
    String[] parts = line.split(" ", 2);
    this.uri = URI.create(parts[0]);
    this.start = parts.length == 2 ? parts[1] : null;
  }

  static NodeProcess start(Path weave) throws IOException {
    return start(weave, null);
  }

  /**
   * @param broker the test's broker, which the process joins, or null for a process with a broker of its own
   */
  static NodeProcess start(Path weave, InMemoryBroker broker) throws IOException {
    return start(weave, broker, Map.of());
  }

  /** @param environment variables that the process gets beside the test's own, such as DATABASE_URL */
  static NodeProcess start(Path weave, InMemoryBroker broker, Map<String, String> environment) throws IOException {
    return start(weave, broker, environment, List.of());
  }

  /** @param more arguments of the command line beside the weave file, the port and the broker, such as --code */
  static NodeProcess start(Path weave, InMemoryBroker broker, Map<String, String> environment, List<String> more)
      throws IOException {
    String node = System.getenv().getOrDefault("HEXAGON_NODE", "node");
    List<String> command = new ArrayList<>(List.of(node, START.toString(), "--weave", weave.toString(), "--port", "0",
        "--broker", broker == null ? "memory" : "stdio"));
    command.addAll(more);
    ProcessBuilder builder = new ProcessBuilder(command);
    builder.environment().putAll(environment);
    Process process = builder.start();
    StringBuffer errors = new StringBuffer();
    Thread.ofVirtual().start(() -> copyErrors(process, errors));
    NodeBroker joined = broker == null ? null : new NodeBroker(broker, process.getOutputStream());
    try {
      return new NodeProcess(process, addressOf(process, joined), errors);
    } catch (IOException failure) {
      awaitEnd(process);
      throw new IOException(failure.getMessage() + "\n" + errors, failure);
    }
  }

  /** A process that failed to start ends on its own; its errors are complete once it has. */
  private static void awaitEnd(Process process) {
    try {
      process.waitFor(SECONDS_TO_STOP, TimeUnit.SECONDS);
    } catch (InterruptedException interrupted) {
      Thread.currentThread().interrupt();
    }
  }

  /** What the process writes to its errors goes to the test's own, and is kept, so a failed start can name it. */
  private static void copyErrors(Process process, StringBuffer errors) {
    try (var lines = new BufferedReader(new InputStreamReader(process.getErrorStream(), StandardCharsets.UTF_8))) {
      lines.lines().forEach(line -> {
        System.err.println(line);
        errors.append(line).append('\n');
      });
    } catch (IOException ignored) {
      // the process ended; what it wrote is kept
    }
  }

  /**
   * A line of the process names its address, and where invented persons begin. A process that ends before it, or takes too long, has failed to start.
   * The lines before it are the subscriptions of a joined broker, and the lines after it go to that broker; without
   * one they are read and dropped, so that a full pipe never blocks the process.
   */
  private static String addressOf(Process process, NodeBroker joined) throws IOException {
    CompletableFuture<String> firstLine = new CompletableFuture<>();
    Thread.ofVirtual().start(() -> readOutput(process, joined, firstLine));
    String line;
    try {
      line = firstLine.get(SECONDS_TO_START, TimeUnit.SECONDS);
    } catch (InterruptedException | ExecutionException | TimeoutException error) {
      process.destroyForcibly();
      throw new IOException("The Node.js build did not name its address in time", error);
    }
    if (line == null || !line.startsWith(LISTENING)) {
      process.destroyForcibly();
      throw new IOException("The Node.js build did not start, it wrote: " + line);
    }
    return line.substring(LISTENING.length());
  }

  private static void readOutput(Process process, NodeBroker joined, CompletableFuture<String> firstLine) {
    try (var lines = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
      String line = lines.readLine();
      while (joined != null && line != null && !line.startsWith(LISTENING)) {
        joined.subscribe(line);
        line = lines.readLine();
      }
      firstLine.complete(line);
      if (joined == null) {
        lines.transferTo(Writer.nullWriter());
        return;
      }
      for (line = lines.readLine(); line != null; line = lines.readLine()) joined.read(line);
      joined.end(null);
    } catch (IOException | RuntimeException error) {
      firstLine.completeExceptionally(error);
      if (joined != null) joined.end(error);
    }
  }

  URI uri() {
    return uri;
  }

  /** Where invented persons begin, with the key, or null where the process has none. */
  String start() {
    return start;
  }

  /** What the process has written to its errors so far. */
  String errors() {
    return errors.toString();
  }

  boolean isAlive() {
    return process.isAlive();
  }

  @Override
  public void close() throws InterruptedException {
    process.destroy();
    if (!process.waitFor(SECONDS_TO_STOP, TimeUnit.SECONDS)) process.destroyForcibly().waitFor();
  }
}
