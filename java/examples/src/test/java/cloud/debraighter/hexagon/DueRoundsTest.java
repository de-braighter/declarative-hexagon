package cloud.debraighter.hexagon;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** The rounds themselves, over offers that end three days before their date. What a store finds stands in the cases of SQL. */
class DueRoundsTest {
  private static final Path WEAVE = Path.of("../../conformance/http/fixtures/due/weave.yaml");
  private static final int PATIENCE_SECONDS = 20;

  /** Hears of each failure that the operator is told. */
  private final List<String> told = new ArrayList<>();

  @AfterEach
  void tellTheStandardErrorAgain() {
    Failures.tell((message, failure) -> System.err.println(message));
  }

  @Test
  void aRoundFindsEveryItemHoweverManyThereAre() throws Exception {
    Offers offers = new Offers(offers(), 201, call -> {});
    try (DueRounds rounds = rounds(offers, Duration.ofDays(1))) {
      rounds.start();
      assertEquals(201, offers.done.stream().distinct().count());
      assertEquals(201, offers.done.size());
      assertEquals(LocalDate.of(2026, 6, 10), offers.latest);
    }
  }

  @Test
  void whatFailsIsTriedAgainAndToldOnce() throws Exception {
    Failures.tell((message, failure) -> told.add(message));
    CountDownLatch tried = new CountDownLatch(3);
    Offers offers = new Offers(offers(), 2, id -> {
      if (id.equals("1000")) throw Problem.conflict("Somebody was faster");
      tried.countDown();
      throw Problem.ruleViolated("Somebody holds the offer");
    });
    try (DueRounds rounds = rounds(offers, Duration.ofMillis(10))) {
      rounds.start();
      assertTrue(tried.await(PATIENCE_SECONDS, TimeUnit.SECONDS));
    }
    assertEquals(List.of("/offers expire is due for 1001, but it failed: Somebody holds the offer"), told);
  }

  @Test
  void nothingBeginsAfterTheEnd() throws Exception {
    Offers offers = new Offers(offers(), 1, id -> {});
    DueRounds rounds = rounds(offers, Duration.ofMillis(10));
    rounds.start();
    rounds.close();
    int done = offers.done.size();
    Thread.sleep(100);
    assertEquals(done, offers.done.size());
  }

  @Test
  void anotherStoreHasToFindWhatIsDue() throws Exception {
    Resource offers = offers();
    Part other = new Part(offers, Hook.Layer.DRIVEN) {};
    DueRounds rounds = new DueRounds(Today.UTC);
    String problem = assertThrows(IllegalArgumentException.class, () -> rounds.add(offers, other, other)).getMessage();
    assertEquals("the driven adapter in the registry does not find the items for which 'expire' is due", problem);
  }

  @Test
  void aDayBeginsInItsTimeZone() {
    Clock clock = Clock.fixed(Instant.parse("2026-12-31T23:30:00Z"), ZoneOffset.UTC);
    assertEquals(LocalDate.of(2026, 12, 31), Today.of(Map.of(), clock).get());
    assertEquals(LocalDate.of(2027, 1, 1), Today.of(Map.of("TIME_ZONE", "Europe/Zurich"), clock).get());
    assertEquals(LocalDate.of(2026, 12, 31), Today.of(Map.of("TIME_ZONE", "America/Argentina/Buenos_Aires"), clock).get());
  }

  private static Resource offers() throws Exception {
    return Declarations.read(WEAVE).resources().get("/offers");
  }

  private static DueRounds rounds(Offers offers, Duration pause) {
    DueRounds rounds = new DueRounds(() -> LocalDate.of(2026, 6, 7), pause);
    rounds.add(offers.resource(), offers, offers);
    return rounds;
  }

  private interface Work {
    void on(String id);
  }

  /** A store with offers that stay due, and the use cases over it. */
  private static final class Offers extends Part implements DueItems {
    private static final int FIRST = 1000;
    private final int count;
    private final Work work;
    private final BlockingQueue<String> done = new LinkedBlockingQueue<>();
    private volatile LocalDate latest;

    Offers(Resource resource, int count, Work work) {
      super(resource, Hook.Layer.USECASE);
      this.count = count;
      this.work = work;
    }

    Resource resource() {
      return resource;
    }

    @Override
    public List<String> due(List<String> states, String date, LocalDate latest, String behind, int limit) {
      assertEquals(List.of("open"), states);
      assertEquals("until", date);
      this.latest = latest;
      List<String> ids = new ArrayList<>();
      for (int id = FIRST; id < FIRST + count; id++) ids.add(String.valueOf(id));
      return ids.stream().filter(id -> id.compareTo(behind) > 0).limit(limit).toList();
    }

    @Override
    protected void prepare(Call<?, ?> call) {
      done.add((String) call.input());
    }

    @Override
    protected void act(Call<String, ObjectNode> call) {
      work.on(call.input());
    }
  }
}
