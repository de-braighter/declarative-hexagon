import assert from "node:assert/strict";
import { randomUUID } from "node:crypto";
import { mkdtempSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { describe, it } from "node:test";
import { fileURLToPath } from "node:url";
import { bodyTextOf, type Request } from "@de-braighter/hexagon-rest";
import pg from "pg";
import {
  type Audit,
  type AuditEntry,
  BESIDE_THE_ITEMS,
  type Hexagon,
  type HexagonOptions,
  hexagonOf,
  playedScenariosOf,
} from "../src/index.ts";

/** The address of a PostgreSQL to run the cases on, as those of the messages have it. */
const ADDRESS = process.env.POSTGRES_URL;

const exampleOf = (path: string): string =>
  fileURLToPath(new URL(`../../../example/${path}`, import.meta.url));

const LENDING: HexagonOptions = {
  weave: exampleOf("lending/weave.yaml"),
  code: [`library=${exampleOf("library/code.ts")}`],
};
/** Its rule of a booking asks for the room, and for the other bookings at that time. */
const ROOMS: HexagonOptions = {
  weave: fileURLToPath(new URL("../../../conformance/http/fixtures/asking/weave.yaml", import.meta.url)),
};
const LOAN = { bookId: "book", memberId: "member", days: 14 };

const requestOf = (method: string, path: string, body?: object): Request => ({
  method,
  path,
  headers: new Map([["content-type", "application/json"]]),
  body: new TextEncoder().encode(body === undefined ? "" : JSON.stringify(body)),
});

const createdLoanOf = async (hexagon: Hexagon): Promise<string> => {
  const created = await hexagon.endpoint(requestOf("POST", "/library/loans", LOAN));
  assert.equal(created.status, 201);
  return JSON.parse(bodyTextOf(created) ?? "{}").id;
};

const auditInto = (entries: AuditEntry[]): Audit => ({
  transact: (work) => work(),
  keep: async (entry) => {
    entries.push(entry);
  },
});

/** Books one room several times for the same hour, all at once. Only one of them may have it. */
const bookAtOnce = async (hexagon: Hexagon): Promise<void> => {
  const room = await hexagon.endpoint(requestOf("POST", "/rooms", { seats: 4, open: true }));
  const booking = { room: JSON.parse(bodyTextOf(room) ?? "{}").id, from: "08", to: "09", persons: 2 };
  const book = () => hexagon.endpoint(requestOf("POST", "/bookings", booking));
  const answers = await Promise.all([book(), book(), book(), book()]);
  const statuses = answers.map(({ status }) => status);
  assert.equal(statuses.filter((status) => status === 201).length, 1, statuses.join());
  assert.ok(
    statuses.every((status) => status < 500),
    statuses.join(),
  );
  const later = await hexagon.endpoint(requestOf("POST", "/bookings", { ...booking, from: "09", to: "10" }));
  assert.equal(later.status, 201);
};

describe("an audit that a program keeps", () => {
  it("leaves a rule what it asks of other items", async () => {
    const entries: AuditEntry[] = [];
    const hexagon = await hexagonOf({ ...ROOMS, audit: auditInto(entries) });
    await bookAtOnce(hexagon);
    assert.deepEqual(
      entries.map(({ resource }) => resource),
      ["/rooms", "/bookings", "/bookings"],
    );
    await hexagon.close();
  });

  it("is kept of the scenarios too", async () => {
    const entries: AuditEntry[] = [];
    const scenarios = join(mkdtempSync(join(tmpdir(), "scenarios-")), "scenarios.yaml");
    writeFileSync(
      scenarios,
      `scenarios:
  a room is taken once:
    - { do: create, at: /rooms, with: { seats: 4, open: true }, name: room }
    - { do: create, at: /bookings, with: { room: { item: room }, from: "08", to: "09", persons: 2 }, name: booking }
`,
    );
    const results = await playedScenariosOf({ ...ROOMS, scenarios, audit: auditInto(entries) });
    assert.deepEqual(results, [{ scenario: "a room is taken once" }]);
    assert.equal(entries.length, 2);
  });

  it("tells of each change, of what has caused it, and of no value", async () => {
    const entries: AuditEntry[] = [];
    const audit = auditInto(entries);
    const hexagon = await hexagonOf({ ...LENDING, audit });
    const id = await createdLoanOf(hexagon);
    await hexagon.endpoint(requestOf("GET", `/library/loans/${id}`));
    await hexagon.endpoint(requestOf("POST", `/library/loans/${id}/approve`));
    const [created, approved, received] = entries;
    assert.equal(entries.length, 3);
    assert.deepEqual(
      [created?.kind, created?.part, created?.resource, created?.itemId, created?.operation],
      ["create", "library", "/loans", id, "POST /library/loans"],
    );
    assert.ok(created?.properties.includes("bookId"));
    assert.deepEqual([approved?.kind, approved?.properties], ["update", ["status"]]);
    assert.equal(approved?.operation, "POST /library/loans/{id}/approve");
    assert.deepEqual([received?.part, received?.operation], ["desk", "/pickups create"]);
    assert.doesNotMatch(JSON.stringify(entries), /"book"|"member"/);
    await hexagon.close();
  });
});

/** Gives the work a schema of its own, with its address and a look into its tables. */
const inSchema = async (
  work: (address: string, texts: (sql: string) => Promise<readonly string[]>) => Promise<void>,
): Promise<void> => {
  const url = new URL((ADDRESS ?? "").replace(/^jdbc:/, ""));
  const schema = `test_${randomUUID().replaceAll("-", "")}`;
  const tables = new pg.Client({
    host: url.hostname,
    port: Number(url.port),
    database: url.pathname.slice(1),
    user: url.searchParams.get("user") ?? "postgres",
    password: url.searchParams.get("password") ?? undefined,
  });
  await tables.connect();
  await tables.query(`create schema ${schema}`);
  const texts = async (sql: string): Promise<readonly string[]> =>
    (await tables.query(sql.replaceAll("SCHEMA", schema))).rows.map(({ text }: { text: string }) => text);
  try {
    await work(`${ADDRESS}&currentSchema=${schema}`, texts);
  } finally {
    await tables.end();
  }
};

const LIBRARY: HexagonOptions = {
  weave: exampleOf("library/weave.yaml"),
  code: [exampleOf("library/code.ts")],
};
const AUDIT = `select entry as text from SCHEMA."__hexagon_audit" order by position`;
const RECORDINGS = `select recording as text from SCHEMA."__hexagon_recordings" order by position`;

describe("an application that is watched in its database", { skip: ADDRESS === undefined }, () => {
  it("stores a change with its entry, or neither", () =>
    inSchema(async (address, texts) => {
      const environment = { DATABASE_URL: address };
      const hexagon = await hexagonOf({ ...LIBRARY, environment, audit: BESIDE_THE_ITEMS });
      const loan = requestOf("POST", "/loans", LOAN);
      assert.equal((await hexagon.endpoint(loan)).status, 201);
      assert.equal((await texts(AUDIT)).length, 1);
      await texts(`drop table SCHEMA."__hexagon_audit"`);
      assert.equal((await hexagon.endpoint(loan)).status, 500);
      assert.deepEqual(await texts("select count(*)::text as text from SCHEMA.loans"), ["1"]);
      await hexagon.close();
    }));

  it("records what a call was sent, what it found and what it answered", () =>
    inSchema(async (address, texts) => {
      const environment = { DATABASE_URL: address };
      const hexagon = await hexagonOf({ ...LIBRARY, environment, recordsCalls: true });
      const created = await hexagon.endpoint(requestOf("POST", "/loans", LOAN));
      const { id } = JSON.parse(bodyTextOf(created) ?? "{}");
      await hexagon.endpoint(requestOf("POST", `/loans/${id}/approve`));
      await hexagon.endpoint(requestOf("POST", `/loans/${id}/approve`));
      await hexagon.close();
      const [first, second, third] = (await texts(RECORDINGS)).map((text) => JSON.parse(text));
      assert.deepEqual([first.operation, first.input, first.found], ["POST /loans", LOAN, []]);
      assert.equal(first.answer.id, id);
      assert.deepEqual([second.id, second.status, second.found.length], [id, 200, 1]);
      assert.deepEqual([second.found[0].item.status, second.answer.status], ["requested", "active"]);
      assert.equal(third.status, 409);
      assert.match(third.problem.detail, /approve/);
      assert.equal(third.found[0].item.status, "active");
    }));
});

describe("the rules of an application that is watched in its database", {
  skip: ADDRESS === undefined,
}, () => {
  it("leaves a rule what it asks of other items, and lets nothing pass it at the same moment", () =>
    inSchema(async (address, texts) => {
      const environment = { DATABASE_URL: address };
      for (const watching of [{ audit: BESIDE_THE_ITEMS }, { recordsCalls: true }] as const) {
        const hexagon = await hexagonOf({ ...ROOMS, environment, ...watching });
        await bookAtOnce(hexagon);
        await hexagon.close();
      }
      const both = await hexagonOf({ ...ROOMS, environment, audit: BESIDE_THE_ITEMS, recordsCalls: true });
      await bookAtOnce(both);
      await both.close();
      assert.equal((await texts(AUDIT)).length, 6);
    }));
});
