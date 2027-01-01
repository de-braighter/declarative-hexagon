import assert from "node:assert/strict";
import { describe, it, type TestContext } from "node:test";
import { setImmediate as nextTurn } from "node:timers/promises";
import { fileURLToPath } from "node:url";
import { bodyTextOf } from "@de-braighter/hexagon-rest";
import {
  type AuditEntry,
  BESIDE_THE_ITEMS,
  type Hexagon,
  type HexagonOptions,
  hexagonOf,
} from "../src/index.ts";
import { todayOf } from "../src/today.ts";
import { ADDRESS, inSchema } from "./postgres-schema.ts";

/** Its bills are reminded after 30 days and warned after 60, and its offers end three days before their date. */
const DUE: HexagonOptions = {
  weave: fileURLToPath(new URL("../../../conformance/http/fixtures/due/weave.yaml", import.meta.url)),
};

const ROUND_MILLISECONDS = 60_000;

/** A clock that a test sets, and the rounds that come with the time of the test. */
const clockOf = (context: TestContext) => {
  context.mock.timers.enable({ apis: ["setInterval"] });
  let now = "2026-06-01T12:00:00Z";
  return {
    clock: () => new Date(now),
    /** Lets a minute pass at this time, and waits until the statuses are the expected ones. */
    roundAt: async (time: string, hexagon: Hexagon, path: string, expected: readonly string[]) => {
      now = time;
      context.mock.timers.tick(ROUND_MILLISECONDS);
      const end = Date.now() + 5_000;
      while (Date.now() < end && String(await statusesOf(hexagon, path)) !== String(expected)) {
        await nextTurn();
      }
      assert.deepEqual(await statusesOf(hexagon, path), expected);
    },
  };
};

const askOf = async (hexagon: Hexagon, method: string, path: string, body?: object) => {
  const answer = await hexagon.endpoint({
    method,
    path,
    ...(method === "GET" ? { query: "sort=note" } : {}),
    headers: new Map(body === undefined ? [] : [["content-type", "application/json"]]),
    body: new TextEncoder().encode(body === undefined ? "" : JSON.stringify(body)),
  });
  assert.ok(answer.status < 300, `${method} ${path}: ${answer.status} ${bodyTextOf(answer)}`);
  return JSON.parse(bodyTextOf(answer) ?? "null");
};

const statusesOf = async (hexagon: Hexagon, path: string): Promise<readonly string[]> =>
  (await askOf(hexagon, "GET", path)).map(({ status }: { status: string }) => status);

/** Makes bills with these dates and sends them, in the order of their notes. */
const billsOf = async (hexagon: Hexagon, dates: readonly (string | undefined)[]): Promise<void> => {
  for (const [index, issued] of dates.entries()) {
    const { id } = await askOf(hexagon, "POST", "/bills", { note: String(1000 + index), issued });
    await askOf(hexagon, "POST", `/bills/${id}/send`);
  }
};

describe("an action that is due by itself", () => {
  it("is done on its day and not before, and never where the date is missing", async (context) => {
    const { clock, roundAt } = clockOf(context);
    const hexagon = await hexagonOf({ ...DUE, clock });
    try {
      await billsOf(hexagon, ["2026-06-01", "2026-06-02", undefined]);
      await roundAt("2026-06-30T23:59:59Z", hexagon, "/bills", ["sent", "sent", "sent"]);
      await roundAt("2026-07-01T00:00:00Z", hexagon, "/bills", ["reminded", "sent", "sent"]);
      await roundAt("2026-07-30T00:00:00Z", hexagon, "/bills", ["reminded", "reminded", "sent"]);
      await roundAt("2026-07-31T00:00:00Z", hexagon, "/bills", ["warned", "reminded", "sent"]);
    } finally {
      await hexagon.close();
    }
  });

  it("begins its day in the time zone of the environment", async (context) => {
    const { clock, roundAt } = clockOf(context);
    const hexagon = await hexagonOf({ ...DUE, clock, environment: { TIME_ZONE: "Europe/Zurich" } });
    try {
      await billsOf(hexagon, ["2026-06-01"]);
      await roundAt("2026-06-30T21:59:59Z", hexagon, "/bills", ["sent"]);
      await roundAt("2026-06-30T22:00:00Z", hexagon, "/bills", ["reminded"]);
    } finally {
      await hexagon.close();
    }
  });
});

describe("an action that is due by itself and fails", () => {
  it("is tried again while a rule refuses it, which the log hears of once", async (context) => {
    const { clock, roundAt } = clockOf(context);
    const said: string[] = [];
    const hexagon = await hexagonOf({ ...DUE, clock, says: (line) => said.push(line) });
    try {
      await askOf(hexagon, "POST", "/offers", { note: "a", until: "2026-06-10", held: true });
      await askOf(hexagon, "POST", "/offers", { note: "b", until: "2026-06-10", held: false });
      await roundAt("2026-06-06T12:00:00Z", hexagon, "/offers", ["open", "open"]);
      await roundAt("2026-06-07T12:00:00Z", hexagon, "/offers", ["open", "expired"]);
      await roundAt("2026-06-07T12:01:00Z", hexagon, "/offers", ["open", "expired"]);
      await nextTurn();
      const failures = said.filter((line) => line.startsWith("/offers expire is due for "));
      assert.equal(failures.length, 1);
      assert.match(failures[0] ?? "", /but it failed: .*Somebody holds the offer/);
    } finally {
      await hexagon.close();
    }
  });
});

describe("the actions that are due by themselves", () => {
  it("find every item, however many there are, and tell the audit what was done", async (context) => {
    const { clock, roundAt } = clockOf(context);
    const entries: AuditEntry[] = [];
    const audit = {
      transact: <Answer>(work: () => Promise<Answer>) => work(),
      keep: async (entry: AuditEntry) => {
        entries.push(entry);
      },
    };
    const hexagon = await hexagonOf({ ...DUE, clock, audit });
    const count = 201;
    try {
      await billsOf(
        hexagon,
        Array.from({ length: count }, () => "2026-06-01"),
      );
      await roundAt("2026-07-01T00:00:00Z", hexagon, "/bills", Array(count).fill("reminded"));
      const reminders = entries.filter(({ operation }) => operation === "/bills remind");
      assert.equal(reminders.length, count);
      assert.ok(
        reminders.every(({ person, properties }) => person === undefined && String(properties) === "status"),
      );
    } finally {
      await hexagon.close();
    }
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
      hexagonOf({ ...DUE, stores: new Map([["/offers", store]]) }),
      /\/offers.*due by themselves/,
    );
  });
});

describe("an action that is due by itself, in a database", { skip: ADDRESS === undefined }, () => {
  it("is done once where two watched instances look at the same moment", (context) =>
    inSchema(async (address, texts) => {
      const { clock, roundAt } = clockOf(context);
      const watched = {
        ...DUE,
        clock,
        environment: { DATABASE_URL: address },
        audit: BESIDE_THE_ITEMS,
        recordsCalls: true,
      } as const;
      const first = await hexagonOf(watched);
      const second = await hexagonOf(watched);
      try {
        await billsOf(first, Array(20).fill("2026-06-01"));
        await roundAt("2026-07-01T00:00:00Z", second, "/bills", Array(20).fill("reminded"));
      } finally {
        await first.close();
        await second.close();
      }
      const audit = await texts(`select entry as text from SCHEMA."__hexagon_audit"`);
      assert.equal(audit.filter((entry) => entry.includes("/bills remind")).length, 20);
    }));
});

describe("the day of an application", () => {
  it("is that of its time zone, and of UTC where none is named", () => {
    const clock = () => new Date("2026-12-31T23:30:00Z");
    assert.equal(todayOf({}, clock)(), "2026-12-31");
    assert.equal(todayOf({ TIME_ZONE: "Europe/Zurich" }, clock)(), "2027-01-01");
    assert.equal(todayOf({ TIME_ZONE: "America/Argentina/Buenos_Aires" }, clock)(), "2026-12-31");
  });

  it("needs a name that is known", () => {
    for (const name of ["", "Zurich", "Europe/Nowhere", "+01:00", "europe/zurich"]) {
      assert.throws(() => todayOf({ TIME_ZONE: name }), /TIME_ZONE must be the name of a time zone/, name);
    }
  });
});
