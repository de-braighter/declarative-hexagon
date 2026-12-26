package cloud.debraighter.hexagon.start;

import cloud.debraighter.hexagon.Failures;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.CountDownLatch;
import sun.misc.Signal;

/** Runs a packaged application, as docs/running.md says. The environment sets everything but the folder. */
public final class Run {
  /** How the process ends. */
  private static final int STOPPED = 0;
  private static final int COULD_NOT_RUN = 1;
  private static final int WRONG = 2;
  private static final int CUT_OFF = 3;

  private final RunLog log;
  private final CountDownLatch asked = new CountDownLatch(1);
  private volatile boolean started;

  private Run(RunLog log) {
    this.log = log;
  }

  public static void main(String[] args) {
    RunLog log = new RunLog(RunSettings.JSON.equals(System.getenv(RunSettings.LOG_FORMAT)), System.err);
    log.hearLibraries();
    Failures.tell(log::error);
    if (args.length != 1) {
      log.error("Usage: Run <folder of a package>. The environment sets the rest, see docs/running.md", null);
      System.exit(WRONG);
    }
    new Run(log).run(Path.of(args[0]));
  }

  private void run(Path folder) {
    List<String> problems = new ArrayList<>();
    RunSettings settings = RunSettings.of(System.getenv(), problems);
    if (settings == null) {
      log.error("The environment is wrong:\n- " + String.join("\n- ", problems), null);
      System.exit(WRONG);
      return;
    }
    RunSettings.unknown(System.getenv()).forEach(name -> log.info(name + " is no variable of an application, so it is not read"));
    // A hook of the JVM for its end would run beside that of the database, which closes it under the last calls.
    Signal.handle(new Signal("TERM"), signal -> askToStop());
    Signal.handle(new Signal("INT"), signal -> askToStop());
    try {
      RunningPackage running = new RunningPackage(PackageFolder.read(folder, build()), settings, log);
      started = true;
      System.out.println("listening " + running.uri());
      // This thread keeps the process alive. The one of the signal does not, and it would end without its exit code.
      asked.await();
      System.exit(running.stop() ? STOPPED : CUT_OFF);
    } catch (WrongPackage e) {
      log.error(e.getMessage(), null);
      System.exit(WRONG);
    } catch (IOException | RuntimeException e) {
      log.error(e.getMessage() == null ? e.toString() : e.getMessage(), null);
      System.exit(COULD_NOT_RUN);
    } catch (InterruptedException e) {
      System.exit(CUT_OFF);
    }
  }

  /** A start may be cut off at any time: a migration happens completely or not at all. */
  private void askToStop() {
    if (!started) System.exit(STOPPED);
    asked.countDown();
  }

  /** The version of this build, which Maven writes. */
  private static String build() throws IOException {
    Properties build = new Properties();
    try (InputStream file = Run.class.getResourceAsStream("/hexagon-build.properties")) {
      build.load(file);
    }
    return build.getProperty("version");
  }
}
