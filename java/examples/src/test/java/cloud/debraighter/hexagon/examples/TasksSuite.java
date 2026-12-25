package cloud.debraighter.hexagon.examples;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cloud.debraighter.hexagon.Aspect;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** Two people work on the same task, and nobody overwrites what they have not seen. */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
abstract class TasksSuite {
  private static final Path TASKS = Path.of("../../example/tasks");
  private static final String TITLE = "{\"title\":\"%s\"}";

  /** While it is set, two callers wait for each other right before the store writes. */
  private static volatile CyclicBarrier meeting;

  private Http http;

  abstract URI start(Path weave) throws Exception;

  abstract void stop();

  /** The hook that lets two callers meet. */
  static Aspect meeting() {
    return registry -> registry.hook("meet", Object.class, Object.class, call -> meet());
  }

  /** Waits for the other caller while a meeting is set; does nothing otherwise. */
  static void meet() {
    CyclicBarrier here = meeting;
    if (here == null) return;
    try {
      here.await(20, TimeUnit.SECONDS);
    } catch (Exception missed) {
      throw new IllegalStateException(missed);
    }
  }

  @BeforeAll
  void startApplication(@TempDir Path directory) throws Exception {
    Files.copy(TASKS.resolve("openapi.yaml"), directory.resolve("openapi.yaml"));
    String weave = Files.readString(TASKS.resolve("weave.yaml"));
    http = new Http(start(Files.writeString(directory.resolve("weave.yaml"),
        weave + "    hooks: { driven.beforeUpdate: meet, driven.beforeDelete: meet }\n")));
  }

  @AfterAll
  void stopApplication() {
    stop();
  }

  private String task() throws Exception {
    return "/tasks/" + http.send("POST", "/tasks", TITLE.formatted("First")).body().path("id").asText();
  }

  private String tag(String task) throws Exception {
    return http.send("GET", task, "").headers().firstValue("ETag").orElseThrow();
  }

  private int change(String task, String how, String title, String tag) throws Exception {
    return switch (how) {
      case "update" -> http.send("PUT", task, TITLE.formatted(title), "If-Match", tag).status();
      case "delete" -> http.send("DELETE", task, "", "If-Match", tag).status();
      default -> http.send("POST", task + "/finish", "", "If-Match", tag).status();
    };
  }

  @Test
  void theTagStaysAsLongAsTheTask() throws Exception {
    String task = task();
    String first = tag(task);
    assertEquals(first, tag(task));
    assertEquals(200, change(task, "update", "Second", first));
    assertNotEquals(first, tag(task));
    assertEquals(200, change(task, "finish", "", tag(task)));
    assertEquals("done", http.send("GET", task, "").body().path("status").asText());
    assertEquals(204, change(task, "delete", "", tag(task)));
  }

  @ParameterizedTest
  @ValueSource(strings = {"update", "delete", "finish"})
  void whoeverKnowsOnlyTheOldStateChangesNothing(String how) throws Exception {
    String task = task();
    String old = tag(task);
    // The first caller finishes the task, so its state does not fit any more either.
    assertEquals(200, change(task, "finish", "", old));
    var stored = http.send("GET", task, "").body();
    assertEquals(412, change(task, how, "Second", old));
    assertEquals(stored, http.send("GET", task, "").body());
  }

  @Test
  void withoutAConditionTheAnswerSaysHowToRepeat() throws Exception {
    String task = task();
    var answers = List.of(http.send("PUT", task, TITLE.formatted("Second")), http.send("DELETE", task, ""),
        http.send("POST", task + "/finish", ""));
    for (var answer : answers) {
      assertEquals(428, answer.status());
      assertTrue(answer.body().path("detail").asText().contains("If-Match"), () -> answer.body().toString());
    }
    // A mistake in the body is told first, and an unknown task is told as soon as there is a condition.
    assertEquals(400, http.send("PUT", task, "{\"title\":\"\"}").status());
    assertEquals("First", http.send("GET", task, "").body().path("title").asText());
  }

  @ParameterizedTest
  @CsvSource(delimiter = '|', quoteCharacter = '\'', value = {
      "*                     | 200",
      "TAG                   | 200",
      "\"other\", TAG        | 200",
      "\"with,comma\",TAG   | 200",
      "W/TAG                 | 412",
      "\"other\"             | 412",
      "other                 | 400",
      "\"open                | 400",
      "*, TAG                | 400"})
  void theHeaderIsReadAsTheStandardSays(String header, int status) throws Exception {
    String task = task();
    assertEquals(status, change(task, "update", "Second", header.replace("TAG", tag(task))));
    assertEquals(status == 200 ? "Second" : "First", http.send("GET", task, "").body().path("title").asText());
  }

  @ParameterizedTest
  @ValueSource(strings = {"update", "delete", "finish"})
  void aDeletedTaskIsNotFound(String how) throws Exception {
    String task = task();
    String old = tag(task);
    assertEquals(204, change(task, "delete", "", old));
    assertEquals(404, change(task, how, "Second", old));
    assertEquals(404, change(task, how, "Second", "*"));
  }

  /** Both have read the latest state and passed every check. Only the store can still tell them apart. */
  @ParameterizedTest
  @CsvSource({"update, TAG, TAG", "delete, TAG, TAG", "finish, TAG, TAG", "finish, *, TAG", "finish, TAG, *", "finish, *, *",
      "delete, *, *", "update, *, *"})
  void onlyOneOfTwoWritesAtTheSameTimeSucceeds(String other, String knows, String otherKnows) throws Exception {
    String task = task();
    String tag = tag(task);
    meeting = new CyclicBarrier(2);
    try {
      var first = CompletableFuture.supplyAsync(() -> unchecked(task, "update", knows.replace("TAG", tag)));
      var second = CompletableFuture.supplyAsync(() -> unchecked(task, other, otherKnows.replace("TAG", tag)));
      List<Integer> answers = List.of(first.get(), second.get());
      assertEquals(1, answers.stream().filter(status -> status < 300).count(), answers::toString);
      // If the deletion was faster, there is nothing left to compare with.
      int refused = other.equals("delete") && second.get() < 300 ? 404 : 412;
      assertTrue(answers.contains(refused), answers::toString);
      if (other.equals("finish")) {
        // What has been confirmed is there, and nothing of the other.
        var stored = http.send("GET", task, "").body();
        assertEquals(first.get() < 300 ? "Second open" : "First done",
            stored.path("title").asText() + " " + stored.path("status").asText());
      }
    } finally {
      meeting = null;
    }
  }

  private int unchecked(String task, String how, String tag) {
    try {
      return change(task, how, "Second", tag);
    } catch (Exception failed) {
      throw new IllegalStateException(failed);
    }
  }
}
