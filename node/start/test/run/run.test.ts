import assert from "node:assert/strict";
import { request } from "node:http";
import { describe, it } from "node:test";
import { setTimeout as pause } from "node:timers/promises";
import { folderOf, NOTES, NOTES_WITHOUT_HOOK } from "./packages.ts";
import { freePortOf, runOf } from "./process.ts";

const createNote = (address: string, text: string): Promise<Response> =>
  fetch(new URL("notes", address), {
    method: "POST",
    headers: { "content-type": "application/json" },
    body: JSON.stringify({ text }),
  });

const healthOf = async (port: number, path: string): Promise<number> =>
  (await fetch(`http://127.0.0.1:${port}${path}`)).status;

/** The status of the list of notes for a caller who names this host. */
const statusForHost = (address: string, host: string): Promise<number | undefined> =>
  new Promise((resolve, reject) => {
    request(new URL("notes", address), { headers: { host } }, (response) => {
      response.resume();
      resolve(response.statusCode);
    })
      .on("error", reject)
      .end();
  });

/** Long enough for a request to reach the hook that waits. */
const ARRIVAL_MILLISECONDS = 300;

describe("hexagon-run when it stops", () => {
  it("ends a call under way before it stops, and ends with 0", async () => {
    const run = runOf(folderOf(NOTES));
    const address = await run.address;
    const created = createNote(address, "800");
    await pause(ARRIVAL_MILLISECONDS);
    run.process.kill("SIGTERM");
    assert.equal((await created).status, 201);
    assert.equal(await run.ended, 0);
  });

  it("is ready until it stops, and lives as long as it works", async () => {
    const healthPort = await freePortOf();
    const run = runOf(folderOf(NOTES), { HEALTH_PORT: String(healthPort) });
    const address = await run.address;
    assert.equal(await healthOf(healthPort, "/livez"), 200);
    assert.equal(await healthOf(healthPort, "/readyz"), 200);
    assert.equal(await healthOf(healthPort, "/notes"), 404);
    const created = createNote(address, "1000");
    await pause(ARRIVAL_MILLISECONDS);
    run.process.kill("SIGTERM");
    await pause(ARRIVAL_MILLISECONDS);
    assert.equal(await healthOf(healthPort, "/livez"), 200);
    assert.equal(await healthOf(healthPort, "/readyz"), 503);
    await created;
    assert.equal(await run.ended, 0);
  });

  it("cuts a call off at the end of STOP_SECONDS, and ends with 3", async () => {
    const run = runOf(folderOf(NOTES), { STOP_SECONDS: "0" });
    const created = createNote(await run.address, "20000");
    created.catch(() => undefined);
    await pause(ARRIVAL_MILLISECONDS);
    run.process.kill("SIGTERM");
    assert.equal(await run.ended, 3);
    await assert.rejects(created);
  });
});

describe("hexagon-run for everybody", () => {
  it("answers to its public address only", async () => {
    const environment = { LISTEN: "all", PUBLIC_ADDRESS: "https://notes.example", DATABASE_URL: "memory" };
    const run = runOf(folderOf(NOTES), environment);
    const address = await run.address;
    assert.equal(await statusForHost(address, "notes.example"), 200);
    assert.equal(await statusForHost(address, "other.example"), 421);
    run.process.kill("SIGTERM");
    await run.ended;
  });
});

/** More than a build may read as one text by default, in the signs of a note. */
const LONG_TEXT = "x".repeat(25_000_000);
const EMPTY_NOTE_BYTES = JSON.stringify({ text: "" }).length;

describe("hexagon-run with MAX_REQUEST_BYTES", () => {
  it("takes a request of that size, and refuses one that is a byte larger", async () => {
    const largest = EMPTY_NOTE_BYTES + LONG_TEXT.length;
    const run = runOf(folderOf(NOTES_WITHOUT_HOOK), { MAX_REQUEST_BYTES: String(largest) });
    const address = await run.address;
    const created = await createNote(address, LONG_TEXT);
    assert.equal(created.status, 201);
    assert.equal(((await created.json()) as { text: string }).text.length, LONG_TEXT.length);
    assert.equal((await createNote(address, `${LONG_TEXT}x`)).status, 413);
    run.process.kill("SIGTERM");
    await run.ended;
  });
});

describe("hexagon-run with a mistake", () => {
  it("ends with 2 when the package is wrong", async () => {
    const run = runOf(folderOf({ ...NOTES, "hooks.js": "export const hooks = {};" }));
    assert.equal(await run.ended, 2);
    assert.match(run.log(), /hook 'wait' is not registered/);
  });

  it("ends with 2 when the hooks cannot be loaded", async () => {
    const run = runOf(folderOf({ ...NOTES, "hooks.js": "export const hooks = {" }));
    assert.equal(await run.ended, 2);
  });

  it("ends with 2 when the environment is wrong, and names every reason", async () => {
    const run = runOf(folderOf(NOTES), { PORT: "http", LISTEN: "all" });
    assert.equal(await run.ended, 2);
    assert.match(run.log(), /PORT must be[\s\S]*PUBLIC_ADDRESS[\s\S]*DATABASE_URL/);
  });

  it("ends with 1 when the database cannot be reached", async () => {
    const run = runOf(folderOf(NOTES), { DATABASE_URL: "jdbc:postgresql://127.0.0.1:1/none" });
    assert.equal(await run.ended, 1);
  });

  it("writes every event as one line of JSON when told to, also a failure in a hook", async () => {
    const hooks = "export const hooks = { wait: () => { throw new Error('one\\ntwo'); } };";
    const run = runOf(folderOf({ ...NOTES, "hooks.js": hooks }), { LOG_FORMAT: "json", DATABASE_PORT: "1" });
    assert.equal((await createNote(await run.address, "0")).status, 500);
    run.process.kill("SIGTERM");
    await run.ended;
    const events = run
      .log()
      .trim()
      .split("\n")
      .map((line) => JSON.parse(line));
    assert.deepEqual(
      events.map(({ level, message }) => [level, message]),
      [
        ["info", "DATABASE_PORT is no variable of an application, so it is not read"],
        ["info", "The data lives in memory and is gone when the application ends"],
        ["error", "one\ntwo"],
      ],
    );
  });
});

describe("hexagon-run with LOG_CALLS", () => {
  const linesOf = async (environment: Readonly<Record<string, string>>, files = NOTES_WITHOUT_HOOK) => {
    const run = runOf(folderOf(files), environment);
    await createNote(await run.address, "a secret");
    run.process.kill("SIGTERM");
    await run.ended;
    return run.log().trim().split("\n");
  };

  it("writes a call with its members beside the words, and nothing that it holds", async () => {
    const lines = await linesOf({ LOG_FORMAT: "json", LOG_CALLS: "on" });
    const call = lines.map((line) => JSON.parse(line)).find(({ event }) => event === "call");
    assert.deepEqual([call.level, call.method, call.path, call.status], ["info", "POST", "/notes", 201]);
    assert.match(call.message, /^POST \/notes: 201 in \d+ ms$/);
    assert.doesNotMatch(lines.join("\n"), /secret/);
  });

  it("leads from an error to its call", async () => {
    const hooks = "export const hooks = { wait: () => { throw new Error('broken'); } };";
    const lines = await linesOf({ LOG_FORMAT: "json", LOG_CALLS: "on" }, { ...NOTES, "hooks.js": hooks });
    const events = lines.map((line) => JSON.parse(line));
    const error = events.find(({ message }) => message === "broken");
    const call = events.find(({ event }) => event === "call");
    assert.deepEqual([call.level, call.status], ["error", 500]);
    assert.equal(error.call, call.call);
  });

  it("writes no call where nothing is said", async () => {
    assert.doesNotMatch((await linesOf({})).join("\n"), /POST/);
  });
});
