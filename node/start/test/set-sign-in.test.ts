import assert from "node:assert/strict";
import { describe, it } from "node:test";
import { fileURLToPath } from "node:url";
import { type ApplicationFiles, memoryFilesOf } from "@de-braighter/hexagon-core";
import { checkWeave } from "../src/checked-weave.ts";
import { type HexagonOptions, hexagonOf } from "../src/hexagon.ts";

const CONTRACT = `
openapi: 3.1.0
info: { title: Things, version: "1" }
security: [ { signIn: [] } ]
paths:
  /things:
    get: { responses: { "200": { description: All, content: { application/json: { schema: { type: array, items: { $ref: "#/components/schemas/Thing" } } } } } } }
components:
  securitySchemes: { signIn: { type: http, scheme: bearer } }
  schemas: { Thing: { type: object, properties: { id: { type: string, readOnly: true }, name: { type: string } } } }
`;

const INNER = "parts:\n  things: { use: things.yaml }\n";

const filesWith = (weave: string, inner = INNER): ApplicationFiles =>
  memoryFilesOf({
    "weave.yaml": weave,
    "inner.yaml": inner,
    "other.yaml": `${INNER}set: { signIn: provider of OpenID Connect }\n`,
    "things.yaml": "openapi: openapi.yaml\nresources: { /things: {} }\n",
    "openapi.yaml": CONTRACT,
  });

const PERSONS = fileURLToPath(new URL("../../../example/expenses/persons.yaml", import.meta.url));

const startWith = async (files: ApplicationFiles, more: Partial<HexagonOptions> = {}): Promise<number> => {
  const hexagon = await hexagonOf({ weave: "weave.yaml", files, ...more });
  const answer = await hexagon.endpoint({
    method: "GET",
    path: "/things",
    headers: new Map(),
    body: new Uint8Array(),
  });
  await hexagon.close();
  return answer.status;
};

describe("a sign-in that a weave file chooses with set", () => {
  it("is the one of the whole application, whichever file chooses it", async () => {
    const own = filesWith(`${INNER}set: { signIn: invented persons }\n`);
    assert.equal(await startWith(own, { persons: PERSONS }), 401);
    const inner = filesWith(
      "parts:\n  inner: { use: inner.yaml }\n",
      `${INNER}set: { signIn: invented persons }\n`,
    );
    assert.equal(await startWith(inner, { persons: PERSONS }), 401);
  });
  it("is refused by a start that has another one or none, and not by a check", async () => {
    const files = filesWith(`${INNER}set: { signIn: provider of OpenID Connect }\n`);
    await assert.rejects(
      startWith(files, { persons: PERSONS }),
      /the catalogue has no 'provider of OpenID Connect' for signIn, known are \[broker in the process, database in memory, invented persons, rest\]/,
    );
    await assert.rejects(
      startWith(files),
      /for signIn, known are \[broker in the process, database in memory, rest\]/,
    );
    await checkWeave({ weave: "weave.yaml", files });
  });
  it("is one, so two files cannot choose two", async () => {
    const files = filesWith(
      "parts:\n  one: { use: inner.yaml, at: /one }\n  other: { use: other.yaml, at: /other }\n",
      `${INNER}set: { signIn: invented persons }\n`,
    );
    await assert.rejects(
      checkWeave({ weave: "weave.yaml", files }),
      /set: the whole application has one signIn, and its files choose several: \[invented persons, provider of OpenID Connect\]/,
    );
  });
});
