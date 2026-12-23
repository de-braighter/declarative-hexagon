package cloud.debraighter.hexagon.examples;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Writer;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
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

  private NodeProcess(Process process, URI uri) {
    this.process = process;
    this.uri = uri;
  }

  static NodeProcess start(Path weave) throws IOException {
    String node = System.getenv().getOrDefault("HEXAGON_NODE", "node");
    Process process = new ProcessBuilder(node, START.toString(), "--weave", weave.toString(), "--port", "0")
        .redirectError(ProcessBuilder.Redirect.INHERIT)
        .start();
    return new NodeProcess(process, addressOf(process));
  }

  /**
   * The first line of the process names its address. A process that ends before it, or takes too long, has failed
   * to start. The rest of its output is read and dropped, so that a full pipe never blocks the process.
   */
  private static URI addressOf(Process process) throws IOException {
    CompletableFuture<String> firstLine = new CompletableFuture<>();
    Thread.ofVirtual().start(() -> readOutput(process, firstLine));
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
    return URI.create(line.substring(LISTENING.length()));
  }

  private static void readOutput(Process process, CompletableFuture<String> firstLine) {
    try (var lines = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
      firstLine.complete(lines.readLine());
      lines.transferTo(Writer.nullWriter());
    } catch (IOException error) {
      firstLine.completeExceptionally(error);
    }
  }

  URI uri() {
    return uri;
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
