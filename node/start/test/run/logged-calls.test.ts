import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { describe, it } from "node:test";
import { folderOf, NOTES, NOTES_WITHOUT_HOOK } from "./packages.ts";
import { runOf } from "./process.ts";

const createNote = (address: string, text: string): Promise<Response> =>
  fetch(new URL("notes", address), {
    method: "POST",
    headers: { "content-type": "application/json" },
    body: JSON.stringify({ text }),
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
    assert.equal(error.callId, call.callId);
  });

  it("writes no call where nothing is said", async () => {
    assert.doesNotMatch((await linesOf({})).join("\n"), /POST/);
  });
});

describe("hexagon-run with LOG_CALLS and messages", () => {
  const catalogFileOf = (name: string): string =>
    readFileSync(new URL(`../../../../example/masterdata/catalog/${name}`, import.meta.url), "utf8");
  const catalog = {
    "package.yaml": 'name: catalog\nversion: 1.0.0\nhexagon: "0.2"\n',
    "weave.yaml": catalogFileOf("weave.yaml"),
    "openapi.yaml": catalogFileOf("openapi.yaml"),
    "asyncapi.yaml": catalogFileOf("asyncapi.yaml"),
  };

  it("keeps the words of a line beside the id of a message", async () => {
    const run = runOf(folderOf(catalog), { LOG_FORMAT: "json", LOG_CALLS: "on" });
    await fetch(new URL("products", await run.address), {
      method: "POST",
      headers: { "content-type": "application/json" },
      body: JSON.stringify({ name: "Lamp" }),
    });
    run.process.kill("SIGTERM");
    await run.ended;
    const lines = run.log().trim().split("\n");
    const sent = lines.map((line) => JSON.parse(line)).find(({ event }) => event === "sent");
    assert.equal(sent.message, `Message ${sent.messageId} on product.created is sent`);
  });
});
