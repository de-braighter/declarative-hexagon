import assert from "node:assert/strict";
import { randomUUID } from "node:crypto";
import { describe, it } from "node:test";
import { fileURLToPath } from "node:url";
import { bodyTextOf, type Request } from "@de-braighter/hexagon-rest";
import pg from "pg";
import {
  type AuditEntry,
  BESIDE_THE_ITEMS,
  type Hexagon,
  type HexagonOptions,
  hexagonOf,
} from "../src/index.ts";

/** The address of a PostgreSQL to run the cases on, as those of the messages have it. */
const ADDRESS = process.env.POSTGRES_URL;

const exampleOf = (path: string): string =>
  fileURLToPath(new URL(`../../../example/${path}`, import.meta.url));

const LENDING: HexagonOptions = {
  weave: exampleOf("lending/weave.yaml"),
  code: [`library=${exampleOf("library/code.ts")}`],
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

describe("an audit that a program keeps", () => {
  it("tells of each change, of what has caused it, and of no value", async () => {
    const entries: AuditEntry[] = [];
    const audit = {
      transact: <Answer>(work: () => Promise<Answer>) => work(),
      keep: async (entry: AuditEntry) => {
        entries.push(entry);
      },
    };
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
