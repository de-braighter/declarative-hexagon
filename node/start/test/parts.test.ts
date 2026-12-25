import assert from "node:assert/strict";
import { describe, it } from "node:test";
import { fileURLToPath } from "node:url";
import { memoryBrokerOf } from "@de-braighter/hexagon-messages";
import { endpointOf, type Request } from "@de-braighter/hexagon-rest";
import { DatabaseKind } from "@de-braighter/hexagon-sql";
import { codeOf } from "../src/code.ts";
import { servedApplicationOf } from "../src/weave.ts";

const MEMORY = { kind: DatabaseKind.memory } as const;
const LENDING = fileURLToPath(new URL("../../../example/lending/weave.yaml", import.meta.url));
const LIBRARY_CODE = fileURLToPath(new URL("../../../example/library/code.ts", import.meta.url));
const POSTGRESQL = {
  kind: DatabaseKind.postgresql,
  address: { config: { host: "nowhere.invalid" }, sslMode: "disable" },
} as const;

const requestOf = (method: string, path: string, body = ""): Request => ({
  method,
  path,
  headers: new Map([["content-type", "application/json"]]),
  body: new TextEncoder().encode(body),
});

describe("servedApplicationOf with parts", () => {
  it("serves every part at its place, and the messages a file hides travel inside", async () => {
    const code = await codeOf([`library=${LIBRARY_CODE}`]);
    const served = await servedApplicationOf(LENDING, memoryBrokerOf(), MEMORY, () => undefined, code);
    const endpoint = endpointOf(served.servedByPath, served.partsByPlace, served.hiddenCalls);
    const loan = JSON.stringify({ bookId: "book-1", memberId: "member-1", days: 14 });
    const created = await endpoint(requestOf("POST", "/library/loans", loan));
    const id = String(JSON.parse(created.body ?? "{}").id);
    await endpoint(requestOf("POST", `/library/loans/${id}/approve`));
    assert.equal((await endpoint(requestOf("GET", `/desk/pickups/${id}`))).status, 200);
    assert.equal((await endpoint(requestOf("GET", "/loans"))).status, 404);
  });

  it("refuses code that names a part the application does not have", async () => {
    const code = await codeOf([`librry=${LIBRARY_CODE}`]);
    await assert.rejects(
      servedApplicationOf(LENDING, memoryBrokerOf(), MEMORY, () => undefined, code),
      /the code names the part librry, which the application does not have/,
    );
  });

  it("refuses parts with a database, until each part has a schema of its own", async () => {
    const code = await codeOf([`library=${LIBRARY_CODE}`]);
    await assert.rejects(
      servedApplicationOf(LENDING, memoryBrokerOf(), POSTGRESQL, () => undefined, code),
      /cannot serve this yet:\n- parts with a database/,
    );
  });
});
