import assert from "node:assert/strict";
import { describe, it } from "node:test";
import { fileURLToPath } from "node:url";
import { bodyTextOf, type Request } from "@de-braighter/hexagon-rest";
import {
  type AuditEntry,
  BESIDE_THE_ITEMS,
  type Hexagon,
  type HexagonOptions,
  hexagonOf,
} from "../src/index.ts";
import { ADDRESS, inSchema } from "./postgres-schema.ts";

/** Its bills and offers get consecutive numbers of the application. */
const NUMBERS: HexagonOptions = {
  weave: fileURLToPath(new URL("../../../conformance/http/fixtures/numbers/weave.yaml", import.meta.url)),
};

const requestOf = (method: string, path: string, body: object): Request => ({
  method,
  path,
  headers: new Map([["content-type", "application/json"]]),
  body: new TextEncoder().encode(JSON.stringify(body)),
});

/** Writes offers at all of the applications at once, and answers the numbers that they got, in order. */
const offersAtOnce = async (hexagons: readonly Hexagon[]): Promise<readonly string[]> => {
  const offer = requestOf("POST", "/offers", { date: "2026-05-01", hours: 2 });
  const answers = await Promise.all(
    [...hexagons, ...hexagons, ...hexagons].map((hexagon) => hexagon.endpoint(offer)),
  );
  const bodies = answers.map((answer) => bodyTextOf(answer) ?? "{}");
  assert.ok(
    answers.every(({ status }) => status === 201),
    bodies.join(),
  );
  return bodies.map((body): string => JSON.parse(body).number).sort();
};

describe("consecutive numbers", () => {
  it("are given beside an audit of the program", async () => {
    const entries: AuditEntry[] = [];
    const audit = {
      transact: <Answer>(work: () => Promise<Answer>) => work(),
      keep: async (entry: AuditEntry) => {
        entries.push(entry);
      },
    };
    const hexagon = await hexagonOf({ ...NUMBERS, audit });
    assert.deepEqual(await offersAtOnce([hexagon]), ["1/2026", "2/2026", "3/2026"]);
    assert.ok(entries.every(({ properties }) => properties.includes("number")));
    await hexagon.close();
  });

  it("are no matter of a store of the program", async () => {
    const store = {
      list: async () => ({ items: [], total: 0 }),
      create: async () => ({}),
      read: async () => undefined,
      update: async () => ({}),
      delete: async () => undefined,
      snapshotOf: async () => undefined,
    };
    await assert.rejects(
      hexagonOf({ ...NUMBERS, stores: new Map([["/offers", store]]) }),
      /\/offers.*number/,
    );
  });
});

describe("consecutive numbers in a database", { skip: ADDRESS === undefined }, () => {
  it("are given once each where two watched instances write at the same moment", () =>
    inSchema(async (address, texts) => {
      const environment = { DATABASE_URL: address };
      const watched = { ...NUMBERS, environment, audit: BESIDE_THE_ITEMS, recordsCalls: true } as const;
      const first = await hexagonOf(watched);
      const second = await hexagonOf(watched);
      assert.deepEqual(
        await offersAtOnce([first, second]),
        [1, 2, 3, 4, 5, 6].map((count) => `${count}/2026`),
      );
      await first.close();
      await second.close();
      const audit = await texts(`select entry as text from SCHEMA."__hexagon_audit"`);
      assert.equal(audit.length, 6);
    }));
});
