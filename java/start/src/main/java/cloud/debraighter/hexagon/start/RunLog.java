package cloud.debraighter.hexagon.start;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.PrintStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.time.Instant;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogManager;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import java.util.logging.SimpleFormatter;

/** Where the events of an application are written. In JSON every event is one line, also where its message has several. */
final class RunLog {
  private static final ObjectMapper JSON = new ObjectMapper();

  private final boolean json;
  private final PrintStream target;

  RunLog(boolean json, PrintStream target) {
    this.json = json;
    this.target = target;
  }

  void info(String message) {
    write("info", message, null);
  }

  void error(String message, Throwable failure) {
    write("error", message, failure);
  }

  /** Lets the libraries write here too, for example the driver of PostgreSQL, but only what goes wrong. */
  void hearLibraries() {
    LogManager.getLogManager().reset();
    Logger root = Logger.getLogger("");
    root.setLevel(Level.WARNING);
    root.addHandler(new Handler() {
      @Override
      public void publish(LogRecord event) {
        if (event.getMessage() == null) return;
        write(event.getLevel().intValue() >= Level.SEVERE.intValue() ? "error" : "info",
            new SimpleFormatter().formatMessage(event), event.getThrown());
      }

      @Override
      public void flush() {}

      @Override
      public void close() {}
    });
  }

  private void write(String level, String message, Throwable failure) {
    if (json) {
      ObjectNode event = JSON.createObjectNode().put("time", Instant.now().toString()).put("level", level).put("message", message);
      if (failure != null) event.put("error", details(failure));
      target.println(event);
    } else {
      target.println(failure == null ? message : message + "\n" + details(failure));
    }
  }

  private static String details(Throwable failure) {
    StringWriter text = new StringWriter();
    failure.printStackTrace(new PrintWriter(text, true));
    return text.toString().stripTrailing();
  }
}
