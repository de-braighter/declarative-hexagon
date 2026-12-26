import assert from "node:assert/strict";
import { mkdtempSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { describe, it } from "node:test";
import { fileURLToPath } from "node:url";
import { diskFileOf } from "@de-braighter/hexagon-files";
import { memoryBrokerOf } from "@de-braighter/hexagon-messages";
import { bodyTextOf, endpointOf, type Request } from "@de-braighter/hexagon-rest";
import { DatabaseKind } from "@de-braighter/hexagon-sql";
import { codeOf, NO_CODE } from "../src/code.ts";
import { inventedPersonsOf } from "../src/invented-persons.ts";
import { rolesByNameOf } from "../src/persons-file.ts";
import { servedApplicationOf } from "../src/weave.ts";

const MEMORY = { kind: DatabaseKind.memory } as const;
const LENDING = diskFileOf(fileURLToPath(new URL("../../../example/lending/weave.yaml", import.meta.url)));
const LIBRARY_CODE = fileURLToPath(new URL("../../../example/library/code.ts", import.meta.url));

const EXPENSES = fileURLToPath(new URL("../../../example/expenses/", import.meta.url));

/** Writes a weave file that holds nothing but the expenses, as a package of one application has it. */
const wrapperOf = (at: string): string => {
  const file = join(mkdtempSync(join(tmpdir(), "wrapped-")), "weave.yaml");
  writeFileSync(file, `parts:\n  expenses: { use: ${EXPENSES}weave.yaml${at} }\n`);
  return file;
};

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
    const endpoint = endpointOf(served.servedByPath, served);
    const loan = JSON.stringify({ bookId: "book-1", memberId: "member-1", days: 14 });
    const created = await endpoint(requestOf("POST", "/library/loans", loan));
    const id = String(JSON.parse(bodyTextOf(created) || "{}").id);
    await endpoint(requestOf("POST", `/library/loans/${id}/approve`));
    assert.equal((await endpoint(requestOf("GET", `/desk/pickups/${id}`))).status, 200);
    assert.equal((await endpoint(requestOf("GET", "/loans"))).status, 404);
  });

  it("refuses code that names a part the application does not have", async () => {
    const code = await codeOf([`library=${LIBRARY_CODE}`, `librry=${LIBRARY_CODE}`]);
    await assert.rejects(
      servedApplicationOf(LENDING, memoryBrokerOf(), MEMORY, () => undefined, code),
      /the code names the part librry, which the application does not have/,
    );
  });
});

describe("the sign-in of an application with parts", () => {
  it("gives a part the page and the sign-in of the whole application", async () => {
    const { signIn } = inventedPersonsOf(rolesByNameOf(`${EXPENSES}persons.yaml`));
    const weave = wrapperOf(", at: /office");
    const served = await servedApplicationOf(
      diskFileOf(weave),
      memoryBrokerOf(),
      MEMORY,
      () => undefined,
      NO_CODE,
      {
        ...signIn,
        personOf: () => ({ id: "Sam", name: "Sam", has: (role) => role === "STAFF" }),
      },
    );
    const endpoint = endpointOf(served.servedByPath, served);
    const expense = JSON.stringify({ title: "Train", amount: 1 });
    assert.equal((await endpoint(requestOf("GET", "/office/expenses"))).status, 200);
    const post = requestOf("POST", "/office/policies", expense);
    const headers = new Map([...post.headers, ["sec-fetch-site", "same-origin"]]);
    assert.equal((await endpoint({ ...post, headers })).status, 403);
    const view = JSON.parse(bodyTextOf(await endpoint(requestOf("GET", "/ui/app.json"))) ?? "{}");
    assert.equal(view.title, "Expenses");
    const who = JSON.parse(bodyTextOf(await endpoint(requestOf("GET", "/ui/person.json"))) ?? "{}");
    assert.deepEqual(Object.keys(who.may), ["/office/expenses", "/office/policies"]);
  });

  it("refuses a part that asks for a person where nobody signs in", async () => {
    await assert.rejects(
      servedApplicationOf(diskFileOf(wrapperOf("")), memoryBrokerOf(), MEMORY, () => undefined),
      /\/expenses: the contract asks for a person, but the application has no sign-in/,
    );
  });
});
