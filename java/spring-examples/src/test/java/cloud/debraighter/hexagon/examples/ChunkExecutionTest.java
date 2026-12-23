package cloud.debraighter.hexagon.examples;

import cloud.debraighter.hexagon.Call;
import cloud.debraighter.hexagon.Hook;
import cloud.debraighter.hexagon.Operation;
import cloud.debraighter.hexagon.Part;
import cloud.debraighter.hexagon.Registry;
import cloud.debraighter.hexagon.Weaver;
import cloud.debraighter.hexagon.batch.ChunkWorker;
import cloud.debraighter.hexagon.generator.RuleSource;
import cloud.debraighter.hexagon.rules.ExactValues;
import cloud.debraighter.hexagon.rules.Kernel;
import cloud.debraighter.hexagon.rules.RuleCompiler;
import cloud.debraighter.hexagon.sql.SqlChunkCheckpoint;
import cloud.debraighter.hexagon.sql.VersionedChunkSource;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.ByteBuffer;
import java.nio.file.Path;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.*;

class ChunkExecutionTest {
  private static final Path EXAMPLE = Path.of("../../example/chunks");
  private static final String PACKAGE = "generated.chunks";
  @TempDir Path directory;

  @Test
  void exactCheckpointRejectsUnsortedRecords() {
    // Version 1, record, two members, then b=true and a=false in deliberately unsorted order.
    byte[] unordered = ByteBuffer.allocate(20).put((byte) 1).put((byte) 6).putInt(2)
        .putInt(1).putChar('b').put((byte) 2)
        .putInt(1).putChar('a').put((byte) 1).array();
    assertThrows(IllegalArgumentException.class, () -> ExactValues.decode(
        Base64.getEncoder().encodeToString(unordered)));
    Map<String, Object> record = Map.of("b", true, "a", false);
    assertEquals(record, ExactValues.decode(ExactValues.encode(record)));
  }

  @Test
  void staleWorkerReloadsOnlyWhenAnotherWorkerAdvanced() throws Exception {
    var fold = ChunkWorker.interpreted(plans().get("priceTotal"));
    var source = new VersionedChunkSource(database("racing-source"));
    put(source, "A", "1");
    put(source, "B", "2");
    put(source, "C", "3");
    var first = source.open("race");
    var second = source.open("race");
    JdbcDataSource workerDb = database("racing-worker");
    var winnerCheckpoints = checkpoint(workerDb, "race", first);
    var staleCheckpoints = checkpoint(workerDb, "race", second);
    ChunkWorker winner = worker(first, winnerCheckpoints, fold);

    var rejection = new IOException("request fails without competing progress");
    var rejecting = new ChunkWorker.Source() {
      public ChunkWorker.Delivery request(String token, int limit) throws Exception { throw rejection; }
      public void finish(String token) throws Exception { second.finish(token); }
    };
    assertSame(rejection, assertThrows(IOException.class, () -> worker(rejecting, staleCheckpoints, fold).step()));
    assertEquals(0, staleCheckpoints.load().revision());

    // The stale worker has loaded revision 0. Pause its request until the winner has committed
    // two chunks, so the first token is no longer the outstanding delivery or its successor.
    var delayed = new ChunkWorker.Source() {
      public ChunkWorker.Delivery request(String token, int limit) throws Exception {
        assertEquals(first.first(), token);
        winner.step();
        winner.step();
        return second.request(token, limit);
      }
      public void finish(String token) throws Exception { second.finish(token); }
    };
    ChunkWorker.State reloaded = worker(delayed, staleCheckpoints, fold).step();
    assertEquals(2, reloaded.revision());
    assertEquals(winnerCheckpoints.load(), reloaded);
    assertEquals("6", worker(second, staleCheckpoints, fold).run().toString());
    assertEquals(ChunkWorker.Phase.DONE, winnerCheckpoints.load().phase());
  }

  @Test
  void exactCheckpointCanResumeOnEitherExecutionPath() throws Exception {
    var plans = plans();
    Kernel.Plan thirds = plans.get("priceThirds");
    Path sources = directory.resolve("sources");
    RuleSource.write(thirds, PACKAGE, "Thirds", sources);
    try (var generated = GeneratedRules.compile(sources, directory)) {
      Class<?> cls = generated.loadClass(PACKAGE + ".Thirds");
      var emitted = generatedFold(cls);
      String first = thirds.advance(null, Map.of("articles", List.of(item("A", "1")), "divisor", 3));
      assertEquals("1/3", thirds.finishCheckpoint(first).toString());
      assertEquals(first, emitted.advance(null, ExactValues.encode(Map.of(
          "articles", List.of(item("A", "1")), "divisor", 3))));
      assertThrows(IllegalArgumentException.class, () -> thirds.advance(first,
          Map.of("articles", List.of(), "divisor", 4)));
      assertThrows(IllegalArgumentException.class, () -> plans.get("priceTotal").finishCheckpoint(first));
      String second = emitted.advance(first, ExactValues.encode(Map.of(
          "articles", List.of(item("B", "1")), "divisor", 3)));
      assertEquals("2/3", thirds.finishCheckpoint(second).toString());
      assertEquals("2/3", ExactValues.decode(emitted.finish(second)).toString());
      Map<String, Object> exact = Kernel.record("null", null, "fraction", thirds.finishCheckpoint(second),
          "list", List.of("x", true, Kernel.number("0.125")));
      assertEquals(exact, ExactValues.decode(ExactValues.encode(exact)));
    }
  }

  @Test
  void stableChunksRecoverAfterIndependentCommitsAndUseTheWovenWorker() throws Exception {
    Kernel.Plan total = plans().get("priceTotal");
    Path sources = directory.resolve("sources");
    RuleSource.write(total, PACKAGE, "Total", sources);
    try (var generated = GeneratedRules.compile(sources, directory)) {
      Class<?> cls = generated.loadClass(PACKAGE + ".Total");
      for (var fold : List.of(ChunkWorker.interpreted(total), generatedFold(cls))) {
        exercise(fold);
      }
    }
  }

  private void exercise(ChunkWorker.Fold fold) throws Exception {
    String name = UUID.randomUUID().toString();
    JdbcDataSource sourceDb = database(name + "-source");
    JdbcDataSource workerDb = database(name + "-worker");
    var source = new VersionedChunkSource(sourceDb);
    put(source, "A", "1.001");
    put(source, "B", "2.502");
    put(source, "C", "2.502");
    var early = source.open("early");
    var checkpoints = checkpoint(workerDb, "early", early);

    // Lost response after the source durably offered A.
    var lostResponse = new ChunkWorker.Source() {
      public ChunkWorker.Delivery request(String token, int limit) throws Exception {
        early.request(token, limit);
        throw new IOException("lost response");
      }
      public void finish(String token) throws Exception { early.finish(token); }
    };
    assertThrows(IOException.class, () -> worker(lostResponse, checkpoints, fold).step());
    assertNull(checkpoints.load().checkpoint());
    assertThrows(IllegalStateException.class, () -> early.request("wrong-token", 1));

    put(source, "A", "8");
    source.remove("B");
    put(source, "D", "4");
    source.open("late");
    put(source, "C", "9"); // Both runs still need C's retired version.
    assertEquals(0, source.collect());

    var reopened = new VersionedChunkSource(sourceDb).open("early");
    assertEquals(early.first(), reopened.first());
    var retry = reopened.request(early.first(), 2); // The outstanding page is unchanged by the new limit.
    assertEquals(List.of(ExactValues.decodeMap(ExactValues.encode(item("A", "1.001")))), retry.items());

    // The worker committed A and lost its process before asking for the successor.
    var lostWorkerCommit = new ChunkWorker.Checkpoints() {
      public ChunkWorker.State load() throws Exception { return checkpoints.load(); }
      public boolean commit(ChunkWorker.State previous, ChunkWorker.State next) throws Exception {
        assertTrue(checkpoints.commit(previous, next));
        throw new IOException("lost worker commit response");
      }
    };
    assertThrows(IOException.class, () -> worker(reopened, lostWorkerCommit, fold).step());
    var recovered = checkpoint(workerDb, "early", reopened);
    assertEquals(1, recovered.load().revision());
    assertEquals(0, source.collect()); // A is retained until its successor is requested.

    worker(reopened, recovered, fold).step(); // B is delivered; A is acknowledged.
    assertEquals(1, source.collect());
    ChunkWorker.State finalPending = worker(reopened, recovered, fold).step();
    assertEquals(ChunkWorker.Phase.FINAL_PENDING, finalPending.phase());
    assertEquals(1, source.collect()); // B can be deleted but C is still needed by both runs.

    // Final acknowledgement committed by the source but its response was lost.
    var lostFinal = new ChunkWorker.Source() {
      public ChunkWorker.Delivery request(String token, int limit) throws Exception {
        return reopened.request(token, limit);
      }
      public void finish(String token) throws Exception {
        reopened.finish(token);
        throw new IOException("lost final acknowledgement response");
      }
    };
    assertThrows(IOException.class, () -> worker(lostFinal, recovered, fold).step());
    assertEquals(ChunkWorker.Phase.FINAL_PENDING, recovered.load().phase());
    assertEquals(0, source.collect()); // The late reader still needs C.

    // The same registered use case supplies either the interpreted or generated fold.
    Part useCase = woven(sourceDb, workerDb, fold);
    assertEquals(0, new BigDecimal("6.01").compareTo(useCase.call(Operation.READ, "early").path("total").decimalValue()));
    assertEquals(0, new BigDecimal("14.50").compareTo(useCase.call(Operation.READ, "late").path("total").decimalValue()));
    assertEquals(1, source.collect()); // No reader still needs the retired C version.

    var cancelled = source.open("cancelled");
    source.remove("A");
    source.remove("C");
    source.remove("D");
    assertEquals(0, source.collect());
    cancelled.cancel();
    assertEquals(3, source.collect());
    assertThrows(IllegalStateException.class, () -> cancelled.request(cancelled.first(), 1));

    var empty = source.open("empty");
    var emptyState = checkpoint(workerDb, "empty", empty);
    var pending = worker(empty, emptyState, fold).step();
    assertEquals(ChunkWorker.Phase.FINAL_PENDING, pending.phase());
    assertEquals("0", worker(empty, emptyState, fold).run().toString());
    assertThrows(IllegalStateException.class, () -> empty.request(empty.first(), 1));
  }

  private static Part woven(JdbcDataSource sourceDb, JdbcDataSource workerDb, ChunkWorker.Fold fold) throws Exception {
    var registry = new Registry()
        .driving(Registry.REST, (resource, useCase) -> useCase)
        .useCase("batchWorker", (resource, driven) -> new Part(resource, Hook.Layer.USECASE) {
          @Override protected void read(Call<String, ObjectNode> call) {
            try {
              var source = new VersionedChunkSource(sourceDb).open(call.input());
              var checkpoints = checkpoint(workerDb, call.input(), source);
              var total = (Kernel.Rational) worker(source, checkpoints, fold).run();
              call.output(JsonNodeFactory.instance.objectNode().put("id", call.input())
                  .put("total", total.decimalExact()));
            } catch (Exception failure) {
              throw new IllegalStateException(failure);
            }
          }
        });
    return Weaver.weave(EXAMPLE.resolve("weave.yaml"), registry).get("/summaries").useCases();
  }

  private static Map<String, Kernel.Plan> plans() throws Exception {
    return RuleCompiler.compile(EXAMPLE.resolve("rules.yaml"), Map.of("openapi", EXAMPLE.resolve("openapi.yaml")));
  }

  private static ChunkWorker.Fold generatedFold(Class<?> generated) {
    return new ChunkWorker.Fold() {
      @Override public String advance(String checkpoint, String page) throws Exception {
        return (String) generated.getMethod("advanceEncoded", String.class, String.class).invoke(null, checkpoint, page);
      }
      @Override public String finish(String checkpoint) throws Exception {
        return (String) generated.getMethod("finishEncodedCheckpoint", String.class).invoke(null, checkpoint);
      }
    };
  }

  private static ChunkWorker worker(ChunkWorker.Source source, ChunkWorker.Checkpoints checkpoints,
      ChunkWorker.Fold fold) {
    return new ChunkWorker(source, checkpoints, fold, "articles", Map.of(), 1);
  }

  private static SqlChunkCheckpoint checkpoint(JdbcDataSource db, String run, VersionedChunkSource.Session source)
      throws Exception {
    return new SqlChunkCheckpoint(db, run, source.first());
  }

  private static Map<String, Object> item(String id, String price) {
    return Map.of("id", id, "price", new BigDecimal(price));
  }

  private static void put(VersionedChunkSource source, String id, String price) throws Exception {
    source.put(id, new BigDecimal(price), item(id, price));
  }

  private JdbcDataSource database(String name) {
    var db = new JdbcDataSource();
    db.setURL("jdbc:h2:file:" + directory.resolve(name).toAbsolutePath().toString().replace('\\', '/'));
    return db;
  }
}
