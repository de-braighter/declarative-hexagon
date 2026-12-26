import assert from "node:assert/strict";
import { randomUUID } from "node:crypto";
import { readFileSync } from "node:fs";
import { describe, it } from "node:test";
import { setTimeout as pause } from "node:timers/promises";
import { fileURLToPath } from "node:url";
import { addressOf } from "@de-braighter/hexagon-rest";
import pg from "pg";
import { hexagonOf } from "../src/hexagon.ts";

const FOLDER = fileURLToPath(new URL("../../../conformance/messages/", import.meta.url));
/** The address of a PostgreSQL to run the cases on; without it they do not run, as the Java build's do not. */
const ADDRESS = process.env.POSTGRES_URL;

/** What a path has to answer, each item as its article and its status. */
interface Expected {
  readonly path: string;
  readonly articles: readonly string[];
}

/** One step of a case: exactly one of its members is there, and `status` beside `request`. See the README of the cases. */
interface Step {
  readonly request?: { readonly method: string; readonly path: string; readonly body?: unknown };
  readonly status?: number;
  readonly kept?: {
    readonly id: string;
    readonly channel: string;
    readonly payload: unknown;
    readonly attempts?: number;
  };
  readonly now?: Expected;
  readonly soon?: Expected;
  readonly waiting?: { readonly channel: string; readonly count: number };
  readonly tried?: { readonly id: string; readonly times: number };
  readonly due?: boolean;
  readonly setAside?: readonly string[];
  readonly withoutOutbox?: boolean;
}

const { cases }: { cases: readonly { name: string; steps: readonly Step[] }[] } = JSON.parse(
  readFileSync(`${FOLDER}kept.json`, "utf8"),
);

const PATIENCE_MILLISECONDS = 15_000;
const LOOK_MILLISECONDS = 50;

/** Looks again and again until the answer is the expected one, or until its patience ends. */
const soon = async (answer: () => Promise<unknown>, expected: unknown): Promise<void> => {
  const end = Date.now() + PATIENCE_MILLISECONDS;
  while (Date.now() < end && JSON.stringify(await answer()) !== JSON.stringify(expected)) {
    await pause(LOOK_MILLISECONDS);
  }
  assert.deepEqual(await answer(), expected);
};

/** The steps of one case, on one running application and on the tables beside its items. */
class Exchange {
  readonly #address: string;
  readonly #tables: pg.Client;

  constructor(address: string, tables: pg.Client) {
    this.#address = address;
    this.#tables = tables;
  }

  async take(step: Step): Promise<void> {
    if (step.request !== undefined) {
      const { method, path, body } = step.request;
      const sent = { headers: { "content-type": "application/json" }, body: JSON.stringify(body) };
      const answer = await fetch(this.#address + path, { method, ...(body === undefined ? {} : sent) });
      assert.equal(answer.status, step.status, await answer.text());
    }
    if (step.kept !== undefined) {
      const { id, channel, payload, attempts } = step.kept;
      await this.#tables.query(
        `insert into "__hexagon_outbox" (id, channel, payload, attempts, due) values ($1, $2, $3, $4, now())`,
        [id, channel, JSON.stringify(payload), attempts ?? 0],
      );
    }
    if (step.now !== undefined) {
      assert.deepEqual(await this.#articles(step.now.path), step.now.articles);
    }
    if (step.soon !== undefined) {
      const { path, articles } = step.soon;
      await soon(() => this.#articles(path), articles);
    }
    await this.#takeOfTables(step);
  }

  async #takeOfTables(step: Step): Promise<void> {
    if (step.waiting !== undefined) {
      const { channel, count } = step.waiting;
      const sql = `select count(*) as text from "__hexagon_outbox" where channel = $1`;
      await soon(() => this.#texts(sql, channel), [String(count)]);
    }
    if (step.tried !== undefined) {
      const { id, times } = step.tried;
      const sql = `select attempts as text from "__hexagon_outbox" where id = $1`;
      await soon(() => this.#texts(sql, id), [String(times)]);
    }
    if (step.due === true) {
      await this.#tables.query(`update "__hexagon_outbox" set due = now()`);
    }
    if (step.setAside !== undefined) {
      const sql = `select receiver || ' ' || id as text from "__hexagon_set_aside" order by id`;
      await soon(() => this.#texts(sql), step.setAside);
    }
    if (step.withoutOutbox === true) {
      await this.#tables.query(`drop table "__hexagon_outbox"`);
    }
  }

  async #texts(sql: string, ...values: string[]): Promise<readonly string[]> {
    return (await this.#tables.query(sql, values)).rows.map((row: { text: unknown }) => String(row.text));
  }

  async #articles(path: string): Promise<readonly string[]> {
    const items: readonly { article: string; status: string }[] = JSON.parse(
      await (await fetch(this.#address + path)).text(),
    );
    return items.map(({ article, status }) => `${article} ${status}`);
  }
}

/** Starts the application of the cases on a schema of its own and takes the steps. */
const play = async (address: string, steps: readonly Step[]): Promise<void> => {
  const url = new URL(address.replace(/^jdbc:/, ""));
  const schema = `test_${randomUUID().replaceAll("-", "")}`;
  const user = url.searchParams.get("user") ?? "postgres";
  const password = url.searchParams.get("password") ?? undefined;
  const tables = new pg.Client({
    host: url.hostname,
    port: Number(url.port),
    database: url.pathname.slice(1),
    user,
    password,
    options: `-c search_path=${schema}`,
  });
  await tables.connect();
  await tables.query(`create schema ${schema}`);
  try {
    await playOn(tables, `${address}${address.includes("?") ? "&" : "?"}currentSchema=${schema}`, steps);
  } finally {
    await tables.end();
  }
};

const playOn = async (tables: pg.Client, database: string, steps: readonly Step[]): Promise<void> => {
  const hexagon = await hexagonOf({
    weave: `${FOLDER}fixtures/parcels/weave.yaml`,
    environment: { DATABASE_URL: database },
  });
  const server = await hexagon.listen(0);
  try {
    const exchange = new Exchange(addressOf(server).replace(/\/$/, ""), tables);
    for (const step of steps) {
      await exchange.take(step);
    }
  } finally {
    server.close();
    server.closeAllConnections();
    await hexagon.close();
  }
};

describe("messages kept beside the items", { skip: ADDRESS === undefined, concurrency: true }, () => {
  for (const { name, steps } of cases) {
    it(name, () => play(ADDRESS ?? "", steps));
  }
});
