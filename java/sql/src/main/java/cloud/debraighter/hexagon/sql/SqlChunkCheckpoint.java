package cloud.debraighter.hexagon.sql;

import cloud.debraighter.hexagon.batch.ChunkWorker;
import cloud.debraighter.hexagon.batch.ChunkWorker.Phase;
import cloud.debraighter.hexagon.batch.ChunkWorker.State;
import javax.sql.DataSource;
import java.sql.SQLException;
import java.util.Objects;

/** Durable worker state in H2 or PostgreSQL. Each commit is independent of the delivery source. */
public final class SqlChunkCheckpoint implements ChunkWorker.Checkpoints {
  private final DataSource database;
  private final String run;

  public SqlChunkCheckpoint(DataSource database, String run, String first) throws SQLException {
    this.database = Objects.requireNonNull(database);
    this.run = ChunkTransactions.plain(Objects.requireNonNull(run));
    ChunkTransactions.plain(Objects.requireNonNull(first));
    ChunkTransactions.commit(database, connection -> {
      var types = ChunkTransactions.typesOf(connection);
      try (var sql = connection.createStatement()) {
        sql.execute("""
            create table if not exists hexagon_chunk_checkpoint (
              run_id varchar primary key, first_token varchar not null,
              revision bigint not null, phase varchar not null, next_token varchar not null,
              checkpoint %1$s, result %1$s)
            """.formatted(types.text()));
      }
      try (var sql = connection.prepareStatement("""
          insert into hexagon_chunk_checkpoint (run_id,first_token,revision,phase,next_token)
          select ?,?,0,'READING',? where not exists
            (select 1 from hexagon_chunk_checkpoint where run_id=?)
          """)) {
        sql.setString(1, run);
        sql.setString(2, first);
        sql.setString(3, first);
        sql.setString(4, run);
        sql.executeUpdate();
      }
      try (var sql = connection.prepareStatement("select first_token from hexagon_chunk_checkpoint where run_id=?")) {
        sql.setString(1, run);
        try (var row = sql.executeQuery()) {
          if (!row.next() || !first.equals(row.getString(1))) {
            throw new IllegalStateException("worker run belongs to another delivery");
          }
        }
      }
      return null;
    });
  }

  @Override
  public State load() throws SQLException {
    return ChunkTransactions.commit(database, connection -> {
      try (var sql = connection.prepareStatement("""
          select revision,phase,next_token,checkpoint,result
          from hexagon_chunk_checkpoint where run_id=?
          """)) {
        sql.setString(1, run);
        try (var row = sql.executeQuery()) {
          if (!row.next()) throw new IllegalStateException("unknown worker run");
          return new State(row.getLong(1), Phase.valueOf(row.getString(2)), row.getString(3),
              row.getString(4), row.getString(5));
        }
      }
    });
  }

  @Override
  public boolean commit(State expected, State next) throws SQLException {
    if (next.revision() != expected.revision() + 1) throw new IllegalArgumentException("invalid checkpoint advance");
    ChunkTransactions.plain(next.token());
    if (next.checkpoint() != null) ChunkTransactions.plain(next.checkpoint());
    if (next.result() != null) ChunkTransactions.plain(next.result());
    return ChunkTransactions.commit(database, connection -> {
      try (var sql = connection.prepareStatement("""
          update hexagon_chunk_checkpoint
          set revision=?,phase=?,next_token=?,checkpoint=?,result=?
          where run_id=? and revision=?
          """)) {
        sql.setLong(1, next.revision());
        sql.setString(2, next.phase().name());
        sql.setString(3, next.token());
        sql.setString(4, next.checkpoint());
        sql.setString(5, next.result());
        sql.setString(6, run);
        sql.setLong(7, expected.revision());
        return sql.executeUpdate() == 1;
      }
    });
  }
}
