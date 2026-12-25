package cloud.debraighter.hexagon.sql;

import cloud.debraighter.hexagon.batch.ChunkWorker;
import cloud.debraighter.hexagon.rules.ExactValues;
import java.math.BigDecimal;
import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/** A versioned feed in H2 or PostgreSQL, ordered by price and id, sharing history across pinned readers. */
public final class VersionedChunkSource {
  private final DataSource database;

  public VersionedChunkSource(DataSource database) throws SQLException {
    this.database = Objects.requireNonNull(database);
    ChunkTransactions.commit(database, connection -> {
      var types = ChunkTransactions.typesOf(connection);
      try (var sql = connection.createStatement()) {
        sql.execute("""
            create table if not exists hexagon_chunk_revision (
              slot int primary key check(slot=1), revision bigint not null)
            """);
        sql.executeUpdate("""
            insert into hexagon_chunk_revision select 1,0
            where not exists (select 1 from hexagon_chunk_revision where slot=1)
            """);
        sql.execute("""
            create table if not exists hexagon_chunk_version (
              item_id varchar not null, price %1$s not null, payload %2$s not null,
              born bigint not null, retired bigint,
              primary key(item_id,born), check(retired is null or retired>born))
            """.formatted(types.decimal(), types.text()));
        sql.execute("""
            create table if not exists hexagon_chunk_reader (
              run_id varchar primary key, pinned bigint not null,
              first_token varchar not null, delivery_token varchar not null, done boolean not null,
              cancelled boolean not null default false,
              last_price %1$s, last_id varchar,
              offered_items %2$s, successor varchar,
              offered_price %1$s, offered_id varchar,
              check((last_price is null)=(last_id is null)),
              check((offered_price is null)=(offered_id is null)))
            """.formatted(types.decimal(), types.text()));
        sql.execute("create index if not exists hexagon_chunk_order on hexagon_chunk_version(price,item_id,born,retired)");
      }
      return null;
    });
  }

  /** Insert or replace a current item. Earlier versions are retained while readers need them. */
  public void put(String id, BigDecimal price, Map<String, ?> item) throws SQLException {
    ChunkTransactions.plain(Objects.requireNonNull(id));
    ChunkTransactions.price(Objects.requireNonNull(price));
    String payload = ExactValues.encode(item);
    ChunkTransactions.commit(database, connection -> {
      long revision = nextRevision(connection);
      retire(connection, id, revision);
      try (var sql = connection.prepareStatement("""
          insert into hexagon_chunk_version(item_id,price,payload,born) values (?,?,?,?)
          """)) {
        sql.setString(1, id);
        sql.setBigDecimal(2, price);
        sql.setString(3, payload);
        sql.setLong(4, revision);
        sql.executeUpdate();
      }
      return null;
    });
  }

  public void remove(String id) throws SQLException {
    ChunkTransactions.plain(Objects.requireNonNull(id));
    ChunkTransactions.commit(database, connection -> {
      retire(connection, id, nextRevision(connection));
      return null;
    });
  }

  /** Retrying the same run returns its original continuation token and its pinned revision. */
  public Session open(String run) throws SQLException {
    ChunkTransactions.plain(Objects.requireNonNull(run));
    return ChunkTransactions.commit(database, connection -> {
      long revision = lock(connection);
      try (var sql = connection.prepareStatement("select first_token from hexagon_chunk_reader where run_id=?")) {
        sql.setString(1, run);
        try (var row = sql.executeQuery()) {
          if (row.next()) return new Session(run, row.getString(1));
        }
      }
      String first = token();
      try (var sql = connection.prepareStatement("""
          insert into hexagon_chunk_reader(run_id,pinned,first_token,delivery_token,done)
          values (?,?,?,?,false)
          """)) {
        sql.setString(1, run);
        sql.setLong(2, revision);
        sql.setString(3, first);
        sql.setString(4, first);
        sql.executeUpdate();
      }
      return new Session(run, first);
    });
  }

  /** The caller sees only opaque tokens and pages. */
  public final class Session implements ChunkWorker.Source {
    private final String run;
    private final String first;

    private Session(String run, String first) {
      this.run = run;
      this.first = first;
    }

    public String first() {
      return first;
    }

    @Override
    public ChunkWorker.Delivery request(String token, int limit) throws SQLException {
      Objects.requireNonNull(token);
      if (limit < 1 || limit == Integer.MAX_VALUE) throw new IllegalArgumentException("invalid chunk limit");
      return ChunkTransactions.commit(database, connection -> {
        lock(connection);
        Progress progress = progress(connection, run);
        if (progress.done() || progress.cancelled()) throw new IllegalStateException("closed run");
        Cursor after = progress.cursor();
        if (progress.offered() != null) {
          if (token.equals(progress.token())) return delivery(progress);
          if (!token.equals(progress.successor())) throw new IllegalStateException("unexpected successor");
          after = progress.offeredCursor();
        } else if (!token.equals(progress.token())) {
          throw new IllegalStateException("unexpected delivery token");
        }
        // Fetch and predecessor acknowledgement are one transaction. No count or offset is needed.
        List<Row> rows = read(connection, progress.pinned(), after, limit + 1);
        boolean more = rows.size() > limit;
        if (more) rows.removeLast();
        Cursor end = rows.isEmpty() ? after : rows.getLast().cursor();
        List<Map<String, Object>> items = rows.stream().map(Row::item).toList();
        String next = more ? token() : null;
        offer(connection, run, token, after, end, ExactValues.encode(items), next);
        return new ChunkWorker.Delivery(token, items, next);
      });
    }

    @Override
    public void finish(String token) throws SQLException {
      Objects.requireNonNull(token);
      ChunkTransactions.commit(database, connection -> {
        lock(connection);
        Progress progress = progress(connection, run);
        if (progress.cancelled() || !token.equals(progress.token()) || progress.successor() != null) {
          throw new IllegalStateException("unexpected final acknowledgement");
        }
        if (progress.done()) return null;
        if (progress.offered() == null) throw new IllegalStateException("no final delivery");
        try (var sql = connection.prepareStatement("""
            update hexagon_chunk_reader set done=true, offered_items=null
            where run_id=?
            """)) {
          sql.setString(1, run);
          sql.executeUpdate();
        }
        return null;
      });
    }

    /** Cancelled runs cannot resume and no longer retain historical versions. */
    public void cancel() throws SQLException {
      ChunkTransactions.commit(database, connection -> {
        lock(connection);
        Progress progress = progress(connection, run);
        if (progress.done()) throw new IllegalStateException("completed run");
        if (!progress.cancelled()) {
          try (var sql = connection.prepareStatement("""
              update hexagon_chunk_reader set cancelled=true, offered_items=null where run_id=?
              """)) {
            sql.setString(1, run);
            sql.executeUpdate();
          }
        }
        return null;
      });
    }
  }

  /** Release only retired versions that no active reader can still receive. */
  public int collect() throws SQLException {
    return ChunkTransactions.commit(database, connection -> {
      lock(connection);
      try (var sql = connection.createStatement()) {
        return sql.executeUpdate("""
            delete from hexagon_chunk_version v where v.retired is not null
            and not exists (
              select 1 from hexagon_chunk_reader r
              where not r.done and not r.cancelled and v.born<=r.pinned and r.pinned<v.retired
              and (r.last_id is null or v.price>r.last_price
                or (v.price=r.last_price and v.item_id>r.last_id)))
            """);
      }
    });
  }

  private static long lock(Connection connection) throws SQLException {
    try (var sql = connection.createStatement();
         var row = sql.executeQuery("select revision from hexagon_chunk_revision where slot=1 for update")) {
      if (!row.next()) throw new IllegalStateException("missing source revision");
      return row.getLong(1);
    }
  }

  private static long nextRevision(Connection connection) throws SQLException {
    long revision = Math.incrementExact(lock(connection));
    try (var sql = connection.prepareStatement("update hexagon_chunk_revision set revision=? where slot=1")) {
      sql.setLong(1, revision);
      sql.executeUpdate();
    }
    return revision;
  }

  private static void retire(Connection connection, String id, long revision) throws SQLException {
    try (var sql = connection.prepareStatement("""
        update hexagon_chunk_version set retired=? where item_id=? and retired is null
        """)) {
      sql.setLong(1, revision);
      sql.setString(2, id);
      sql.executeUpdate();
    }
  }

  private record Cursor(BigDecimal price, String id) {}
  private record Row(Cursor cursor, Map<String, Object> item) {}
  private record Progress(long pinned, String token, boolean done, boolean cancelled, Cursor cursor,
                          String offered, String successor, Cursor offeredCursor) {}

  private static Progress progress(Connection connection, String run) throws SQLException {
    try (var sql = connection.prepareStatement("""
        select pinned,delivery_token,done,cancelled,last_price,last_id,offered_items,successor,offered_price,offered_id
        from hexagon_chunk_reader where run_id=?
        """)) {
      sql.setString(1, run);
      try (var row = sql.executeQuery()) {
        if (!row.next()) throw new IllegalStateException("unknown source run");
        return new Progress(row.getLong(1), row.getString(2), row.getBoolean(3), row.getBoolean(4),
            cursor(row.getBigDecimal(5), row.getString(6)), row.getString(7), row.getString(8),
            cursor(row.getBigDecimal(9), row.getString(10)));
      }
    }
  }

  private static Cursor cursor(BigDecimal price, String id) {
    return id == null ? null : new Cursor(price, id);
  }

  private static List<Row> read(Connection connection, long pinned, Cursor after, int limit) throws SQLException {
    String continuation = after == null ? "" : " and (price>? or (price=? and item_id>?))";
    try (var sql = connection.prepareStatement("""
        select price,item_id,payload from hexagon_chunk_version
        where born<=? and (retired is null or ?<retired)
        """ + continuation + " order by price,item_id fetch first ? rows only")) {
      sql.setLong(1, pinned);
      sql.setLong(2, pinned);
      int index = 3;
      if (after != null) {
        sql.setBigDecimal(index++, after.price());
        sql.setBigDecimal(index++, after.price());
        sql.setString(index++, after.id());
      }
      sql.setInt(index, limit);
      try (var result = sql.executeQuery()) {
        List<Row> rows = new ArrayList<>();
        while (result.next()) rows.add(new Row(new Cursor(result.getBigDecimal(1), result.getString(2)),
            ExactValues.decodeMap(result.getString(3))));
        return rows;
      }
    }
  }

  private static void offer(Connection connection, String run, String token, Cursor after, Cursor end,
      String offered, String successor) throws SQLException {
    try (var sql = connection.prepareStatement("""
        update hexagon_chunk_reader
        set delivery_token=?, last_price=?, last_id=?, offered_items=?, successor=?, offered_price=?, offered_id=?
        where run_id=?
        """)) {
      sql.setString(1, token);
      sql.setBigDecimal(2, after == null ? null : after.price());
      sql.setString(3, after == null ? null : after.id());
      sql.setString(4, offered);
      sql.setString(5, successor);
      sql.setBigDecimal(6, end == null ? null : end.price());
      sql.setString(7, end == null ? null : end.id());
      sql.setString(8, run);
      sql.executeUpdate();
    }
  }

  @SuppressWarnings("unchecked")
  private static ChunkWorker.Delivery delivery(Progress progress) {
    return new ChunkWorker.Delivery(progress.token(),
        (List<Map<String, Object>>) ExactValues.decode(progress.offered()), progress.successor());
  }

  private static String token() {
    return UUID.randomUUID().toString();
  }
}
