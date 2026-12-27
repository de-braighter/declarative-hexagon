package cloud.debraighter.hexagon.sql;

import cloud.debraighter.hexagon.LongTexts;
import cloud.debraighter.hexagon.messages.Delivery;
import cloud.debraighter.hexagon.messages.Message;
import cloud.debraighter.hexagon.messages.Outcome;
import cloud.debraighter.hexagon.messages.Postbox;
import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.sql.SQLException;
import java.util.function.Function;

/** The messages of a part in the tables beside its items. */
public final class SqlPostbox implements Postbox {
  /** The lock of whoever sends the messages of a schema: one instance at a time keeps their order. */
  private static final String SENDING = "1751480425, hashtext(current_schema())";
  /** A broker does not deliver a message again after so long. */
  private static final int NOTE_DAYS = 30;
  /** The first message that is due, and before which no other one of its channel waits. */
  private static final String NEXT = "select position, id, channel, payload, attempts from " + MessageTables.OUTBOX + " waiting"
      + " where due <= now() and not exists (select 1 from " + MessageTables.OUTBOX + " earlier"
      + " where earlier.channel = waiting.channel and earlier.position < waiting.position) order by position limit 1";
  private static final ObjectMapper JSON = new ObjectMapper(LongTexts.factory())
      .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
      .enable(JsonGenerator.Feature.WRITE_BIGDECIMAL_AS_PLAIN);

  private final Transactions transactions;

  /** @param transactions the connections that the stores of the items use, too */
  public SqlPostbox(Transactions transactions) {
    this.transactions = transactions;
  }

  @FunctionalInterface
  private interface Statement<T> {
    T on(Sql sql) throws SQLException;
  }

  private <T> T ask(Statement<T> statement) {
    try (var connection = transactions.getConnection()) {
      return statement.on(Sql.on(connection));
    } catch (SQLException e) {
      throw new IllegalStateException("The messages: " + e.getMessage(), e);
    }
  }

  @Override
  public void transact(Runnable work) {
    transactions.transact(() -> {
      work.run();
      return null;
    });
  }

  @Override
  public boolean isInTransaction() {
    return transactions.isUnderWay();
  }

  @Override
  public void afterCommit(Runnable work) {
    transactions.afterCommit(work);
  }

  @Override
  public void keep(Message message) {
    ask(sql -> sql.execute("insert into " + MessageTables.OUTBOX + " (id, channel, payload, attempts, due) values (?, ?, ?, 0, now())",
        message.id(), message.channel(), text(message)));
  }

  @Override
  public Message sendNext(Function<Delivery, Outcome> send) {
    return transactions.transact(() -> {
      Next next = ask(SqlPostbox::next);
      if (next == null) return null;
      // A receiver in this process must store its change on its own, whatever comes of the sending.
      Outcome outcome = transactions.outside(() -> send.apply(next.delivery()));
      ask(sql -> settle(sql, next, outcome));
      return next.delivery().message();
    });
  }

  private record Next(long position, Delivery delivery) {}

  private static Next next(Sql sql) throws SQLException {
    // Only one process has the file of H2, and it sends on one thread.
    if (sql.dialect() == Dialect.POSTGRESQL && !sql.yes("select pg_try_advisory_xact_lock(" + SENDING + ")")) return null;
    try (var statement = sql.connection().createStatement(); var rows = statement.executeQuery(NEXT)) {
      if (!rows.next()) return null;
      Message message = new Message(rows.getString("id"), rows.getString("channel"), payload(rows.getString("payload")));
      return new Next(rows.getLong("position"), new Delivery(message, rows.getInt("attempts") + 1));
    }
  }

  private static int settle(Sql sql, Next next, Outcome outcome) throws SQLException {
    if (outcome.isDone()) return sql.execute("delete from " + MessageTables.OUTBOX + " where position = ?", next.position());
    String due = sql.dialect() == Dialect.H2 ? "dateadd(millisecond, ?, current_timestamp)" : "clock_timestamp() + ? * interval '1 millisecond'";
    return sql.execute("update " + MessageTables.OUTBOX + " set attempts = ?, due = " + due + " where position = ?",
        next.delivery().attempt(), outcome.againAfter().toMillis(), next.position());
  }

  @Override
  public boolean note(String receiver, Message message) {
    String values = " into " + MessageTables.INBOX + " (receiver, id, received) values (?, ?, now())";
    return ask(sql -> {
      if (sql.dialect() == Dialect.POSTGRESQL) {
        return sql.execute("insert" + values + " on conflict do nothing", receiver, message.id()) > 0;
      }
      try (var query = sql.connection().prepareStatement("select 1 from " + MessageTables.INBOX + " where receiver = ? and id = ?")) {
        query.setString(1, receiver);
        query.setString(2, message.id());
        if (query.executeQuery().next()) return false;
      }
      return sql.execute("insert" + values, receiver, message.id()) > 0;
    });
  }

  @Override
  public void setAside(String receiver, Message message, String reason) {
    ask(sql -> sql.execute("insert into " + MessageTables.SET_ASIDE
        + " (receiver, id, channel, payload, reason, happened) values (?, ?, ?, ?, ?, now())",
        receiver, message.id(), message.channel(), text(message), reason));
  }

  @Override
  public void forgetOldNotes() {
    ask(sql -> sql.execute("delete from " + MessageTables.INBOX + " where received < now() - interval '" + NOTE_DAYS + "' day"));
  }

  private static String text(Message message) {
    try {
      return JSON.writeValueAsString(message.payload());
    } catch (JsonProcessingException e) {
      throw new IllegalStateException(e);
    }
  }

  private static ObjectNode payload(String text) {
    try {
      return JSON.readValue(text, ObjectNode.class);
    } catch (JsonProcessingException e) {
      throw new IllegalStateException("A kept message is no JSON object, so somebody has changed it by hand", e);
    }
  }
}
