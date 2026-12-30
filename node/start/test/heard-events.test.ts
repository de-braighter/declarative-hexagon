import assert from "node:assert/strict";
import { describe, it } from "node:test";
import { fileURLToPath } from "node:url";
import { bodyTextOf, type Request } from "@de-braighter/hexagon-rest";
import { type ApplicationEvent, type Hexagon, type HexagonOptions, hexagonOf } from "../src/index.ts";

const exampleOf = (path: string): string =>
  fileURLToPath(new URL(`../../../example/${path}`, import.meta.url));

const requestOf = (method: string, path: string, body?: object): Request => ({
  method,
  path,
  headers: new Map([
    ["content-type", "application/json"],
    ["accept", "application/json, text/event-stream"],
  ]),
  body: new TextEncoder().encode(body === undefined ? "" : JSON.stringify(body)),
});

interface Heard {
  readonly hexagon: Hexagon;
  /** What has been heard since the last time, without what differs in each run. */
  events(): readonly ApplicationEvent[];
}

const heardOf = async (options: HexagonOptions): Promise<Heard> => {
  const heard: ApplicationEvent[] = [];
  const hexagon = await hexagonOf({ ...options, hears: (event) => heard.push(event) });
  return { hexagon, events: () => heard.splice(0) };
};

const LENDING: HexagonOptions = {
  weave: exampleOf("lending/weave.yaml"),
  code: [`library=${exampleOf("library/code.ts")}`],
};
const LOAN = { bookId: "secret-book", memberId: "secret-member", days: 14 };

const createdLoanOf = async ({ hexagon }: Heard): Promise<string> => {
  const created = await hexagon.endpoint(requestOf("POST", "/library/loans", LOAN));
  assert.equal(created.status, 201);
  return JSON.parse(bodyTextOf(created) ?? "{}").id;
};

const placeAndStatusOf = (event: ApplicationEvent | undefined): unknown =>
  event?.event === "call" ? [event.method, event.path, event.operation, event.status] : event;

describe("a hexagon that somebody hears", () => {
  it("tells of a call by the path of its contract, and of nothing that it holds", async () => {
    const heard = await heardOf(LENDING);
    const id = await createdLoanOf(heard);
    await heard.hexagon.endpoint(requestOf("GET", `/library/loans/${id}`));
    const events = heard.events();
    assert.deepEqual(events.map(placeAndStatusOf), [
      ["POST", "/library/loans", undefined, 201],
      ["GET", "/library/loans/{id}", undefined, 200],
    ]);
    assert.doesNotMatch(JSON.stringify(events), new RegExp(`secret|${id}`));
    await heard.hexagon.close();
  });

  it("leads by the id of a message from the call that sent it to its receiver", async () => {
    const heard = await heardOf(LENDING);
    const id = await createdLoanOf(heard);
    heard.events();
    await heard.hexagon.endpoint(requestOf("POST", `/library/loans/${id}/approve`));
    const events = heard.events();
    const sent = events.find(({ event }) => event === "sent");
    const received = events.find((event) => event.event === "received");
    const call = events.find((event) => event.event === "call");
    assert.ok(sent?.event === "sent" && received?.event === "received" && call?.event === "call");
    assert.equal(sent.callId, call.callId);
    assert.equal(sent.part, "library");
    assert.equal(received.messageId, sent.messageId);
    assert.notEqual(received.callId, call.callId);
    assert.deepEqual(
      [received.part, received.receiver, received.reception],
      ["desk", "/pickups create", "done"],
    );
    await heard.hexagon.close();
  });
});

describe("a hexagon that somebody hears refuse", () => {
  it("names no item, also where the method or the body is wrong", async () => {
    const heard = await heardOf(LENDING);
    await heard.hexagon.endpoint(requestOf("GET", "/library/loans/secret/approve"));
    await heard.hexagon.endpoint(requestOf("PUT", "/library/books/secret", []));
    assert.deepEqual(heard.events().map(placeAndStatusOf), [
      ["GET", "/library/loans/{id}/approve", undefined, 405],
      ["PUT", "/library/books/{id}", undefined, 400],
    ]);
    await heard.hexagon.close();
  });

  it("tells of a refusal, and of a path that no contract has", async () => {
    const heard = await heardOf(LENDING);
    await heard.hexagon.endpoint(requestOf("POST", "/library/loans", { ...LOAN, days: 0 }));
    await heard.hexagon.endpoint(requestOf("GET", `/nowhere/${"x".repeat(500)}`));
    const [refused, unknown] = heard.events();
    assert.deepEqual(placeAndStatusOf(refused), ["POST", "/library/loans", undefined, 400]);
    assert.ok(unknown?.event === "call");
    assert.equal(unknown.status, 404);
    assert.equal(unknown.path.length, 200);
    await heard.hexagon.close();
  });
});

const toolCallOf = (name: string, argumentsOfTool: object): Request =>
  requestOf("POST", "/mcp", {
    jsonrpc: "2.0",
    id: 1,
    method: "tools/call",
    params: { name, arguments: argumentsOfTool },
  });

describe("a hexagon that an agent calls", () => {
  it("tells which operation the agent has reached, and how that one ended", async () => {
    const heard = await heardOf({ weave: exampleOf("masterdata/catalog/weave.yaml"), mcp: true });
    const listed = await heard.hexagon.endpoint(
      requestOf("POST", "/mcp", { jsonrpc: "2.0", id: 1, method: "tools/list" }),
    );
    const tools = JSON.parse(bodyTextOf(listed) ?? "{}").result.tools.map(
      ({ name }: { name: string }) => name,
    );
    const create = tools.find((name: string) => name.endsWith("create"));
    const read = tools.find((name: string) => name.endsWith("read"));
    await heard.hexagon.endpoint(toolCallOf(create, { values: { name: "Lamp" } }));
    await heard.hexagon.endpoint(toolCallOf(read, { id: "none" }));
    const calls = heard.events().filter(({ event }) => event === "call");
    assert.deepEqual(calls.map(placeAndStatusOf), [
      ["POST", "/mcp", undefined, 200],
      ["POST", "/mcp", "POST /products", 201],
      ["POST", "/mcp", "GET /products/{id}", 404],
    ]);
    await heard.hexagon.close();
  });
});
