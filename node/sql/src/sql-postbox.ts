import { isObject } from "@de-braighter/hexagon-core";
import { jsonOfText, textOfJson } from "@de-braighter/hexagon-flow";
import type { Delivery, Message, Outcome, Postbox } from "@de-braighter/hexagon-messages";
import type { Connections, Query } from "./connections.ts";
import { MessageTable } from "./message-tables.ts";
import type { Row } from "./values.ts";

/** The lock of whoever sends the messages of a schema, as the Java build takes it: one instance at a time keeps their order. */
const SENDING = "1751480425, hashtext(current_schema())";

/** How long a note is kept, in days. A broker does not deliver a message again after so long. */
const NOTE_DAYS = 30;

/** The first message that is due, and before which no other one of its channel waits. */
const NEXT = `select position, id, channel, payload, attempts from ${MessageTable.outbox} waiting where due <= now()
  and not exists (select 1 from ${MessageTable.outbox} earlier where earlier.channel = waiting.channel and earlier.position < waiting.position)
  order by position limit 1`;

/** The messages of a part in the tables beside its items (Postbox of the Java build). */
export const sqlPostboxOf = ({ query, transactions }: Connections): Postbox => ({
  transact: transactions.transact,
  afterCommit: transactions.afterCommit,
  isInTransaction: () => transactions.current() !== undefined,
  keep: async ({ id, channel, payload }) => {
    await query(
      `insert into ${MessageTable.outbox} (id, channel, payload, attempts, due) values ($1, $2, $3, 0, now())`,
      [id, channel, textOfJson(payload)],
    );
  },
  sendNext: (send) =>
    transactions.transact(async () => {
      if (!(await isAloneIn(query))) {
        return undefined;
      }
      const row = (await query(NEXT))[0];
      if (row === undefined) {
        return undefined;
      }
      const delivery = deliveryOf(row);
      // A receiver in this process must store its change on its own, whatever comes of the sending.
      const outcome = await transactions.outside(() => send(delivery));
      await settle(query, Number(row.position), delivery, outcome);
      return delivery;
    }),
  note: async (receiver, { id }) =>
    (
      await query(
        `insert into ${MessageTable.inbox} (receiver, id, received) values ($1, $2, now()) on conflict do nothing returning 1`,
        [receiver, id],
      )
    ).length > 0,
  setAside: async (receiver, { id, channel, payload }: Message, reason) => {
    await query(
      `insert into ${MessageTable.setAside} (receiver, id, channel, payload, reason, happened) values ($1, $2, $3, $4, $5, now())`,
      [receiver, id, channel, textOfJson(payload), reason],
    );
  },
  forgetOldNotes: async () => {
    await query(`delete from ${MessageTable.inbox} where received < now() - interval '${NOTE_DAYS} days'`);
  },
});

const isAloneIn = async (query: Query): Promise<boolean> =>
  (await query(`select pg_try_advisory_xact_lock(${SENDING}) as alone`))[0]?.alone === true;

const deliveryOf = (row: Row): Delivery => {
  const payload = jsonOfText(String(row.payload));
  return {
    id: String(row.id),
    channel: String(row.channel),
    payload: isObject(payload) ? payload : {},
    attempt: Number(row.attempts) + 1,
  };
};

const settle = async (
  query: Query,
  position: number,
  delivery: Delivery,
  outcome: Outcome,
): Promise<void> => {
  if (outcome.againAfterMilliseconds === undefined) {
    await query(`delete from ${MessageTable.outbox} where position = $1`, [position]);
    return;
  }
  await query(
    `update ${MessageTable.outbox} set attempts = $2, due = clock_timestamp() + $3 * interval '1 millisecond' where position = $1`,
    [position, delivery.attempt, outcome.againAfterMilliseconds],
  );
};
