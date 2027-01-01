import assert from "node:assert/strict";
import { describe, it } from "node:test";
import { fileURLToPath } from "node:url";
import { bodyTextOf, type Request } from "@de-braighter/hexagon-rest";
import { type AuditEntry, type Hexagon, type HexagonOptions, hexagonOf } from "../src/index.ts";
import { ADDRESS, inSchema } from "./postgres-schema.ts";

/** Its sales are the paid bills of each month and customer. */
const GROUPS: HexagonOptions = {
  weave: fileURLToPath(new URL("../../../conformance/http/fixtures/groups/weave.yaml", import.meta.url)),
};

const answerTo = async (hexagon: Hexagon, method: string, path: string, body?: object): Promise<unknown> => {
  const request: Request = {
    method,
    path,
    headers: new Map(body === undefined ? [] : [["content-type", "application/json"]]),
    body: new TextEncoder().encode(body === undefined ? "" : JSON.stringify(body)),
  };
  return JSON.parse(bodyTextOf(await hexagon.endpoint(request)) ?? "null");
};

const BILL = { customer: "Zoe", issued: "2026-05-31", amount: 10.1, pieces: 1, status: "paid" };
const SALE = { id: "2026-05|Zoe", month: "2026-05", customer: "Zoe", amount: 20.2, bills: 2 };

/** Sells twice, reads the sale of the month, and ends the application. */
const checkSales = async (hexagon: Hexagon): Promise<void> => {
  try {
    await answerTo(hexagon, "POST", "/bills", BILL);
    await answerTo(hexagon, "POST", "/bills", BILL);
    assert.deepEqual(await answerTo(hexagon, "GET", "/sales"), [SALE]);
    assert.deepEqual(await answerTo(hexagon, "GET", "/sales/2026-05|Zoe"), SALE);
  } finally {
    await hexagon.close();
  }
};

describe("groups of items", () => {
  it("are read beside an audit of the program and a record of the calls", async () => {
    const entries: AuditEntry[] = [];
    const audit = {
      transact: <Answer>(work: () => Promise<Answer>) => work(),
      keep: async (entry: AuditEntry) => {
        entries.push(entry);
      },
    };
    const hexagon = await hexagonOf({ ...GROUPS, audit, recordsCalls: true });
    await checkSales(hexagon);
    assert.ok(entries.length > 0);
  });

  for (const path of ["/sales", "/bills"]) {
    it(`are no matter of a store of the program at ${path}`, async () => {
      const store = {
        list: async () => ({ items: [], total: 0 }),
        create: async () => ({}),
        read: async () => undefined,
        update: async () => ({}),
        delete: async () => undefined,
        snapshotOf: async () => undefined,
      };
      await assert.rejects(hexagonOf({ ...GROUPS, stores: new Map([[path, store]]) }), /groups/);
    });
  }
});

describe("groups of items in a database", { skip: ADDRESS === undefined }, () => {
  it("are read beside a record of the calls", () =>
    inSchema(async (address) => {
      const hexagon = await hexagonOf({
        ...GROUPS,
        environment: { DATABASE_URL: address },
        recordsCalls: true,
      });
      await checkSales(hexagon);
    }));
});
