import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { join } from "node:path";
import { describe, it } from "node:test";
import { fileURLToPath } from "node:url";
import { bodyTextOf, type Request } from "@de-braighter/hexagon-rest";
import { codeOf } from "../src/code.ts";
import { checkWeave, hexagonOf, playedScenariosOf, type Store } from "../src/index.ts";
import { packageOf } from "../src/run/package-folder.ts";
import { folderOf, NOTES_WITHOUT_HOOK } from "./run/packages.ts";

const CODE = fileURLToPath(new URL("fixtures/code/", import.meta.url));
const STORES = join(CODE, "stores.ts");
const LIST: Request = { method: "GET", path: "/notes", headers: new Map(), body: new Uint8Array() };
const EMPTY_AT_FIRST = `scenarios:
  It starts empty:
    - { do: list, at: /notes, then: [] }
`;

const notesOf = async (options: { code: readonly string[]; stores?: ReadonlyMap<string, Store> }) => {
  const said: string[] = [];
  const weave = join(folderOf(NOTES_WITHOUT_HOOK), "weave.yaml");
  const hexagon = await hexagonOf({ weave, ...options, says: (line) => said.push(line) });
  const notes: unknown = JSON.parse(bodyTextOf(await hexagon.endpoint(LIST)));
  await hexagon.close();
  return { notes, said };
};

describe("the stores that a module exports", () => {
  it("keep the items in place of the start, which then needs no database", async () => {
    const { notes, said } = await notesOf({ code: [STORES] });
    assert.deepEqual(notes, [{ id: "1", text: "kept elsewhere" }]);
    assert.deepEqual(said, []);
  });
  it("step back where the program gives a store for the same resource", async () => {
    const [store] = [...((await codeOf([STORES])).storesByPart?.get("")?.values() ?? [])];
    assert.ok(store);
    const given = { ...store, list: async () => ({ items: [], total: 0 }) };
    assert.deepEqual((await notesOf({ code: [STORES], stores: new Map([["/notes", given]]) })).notes, []);
  });
  it("come with a package in its module of hooks", async () => {
    const folder = folderOf({ ...NOTES_WITHOUT_HOOK, "hooks.ts": readFileSync(STORES, "utf8") });
    const found = packageOf(folder, "0.2.1");
    const hexagon = await hexagonOf({ weave: found.weave, code: found.code });
    assert.match(bodyTextOf(await hexagon.endpoint(LIST)), /kept elsewhere/);
    await hexagon.close();
  });
  it("must belong to a resource, which the check says too", async () => {
    const weave = fileURLToPath(new URL("../../../example/tasks/weave.yaml", import.meta.url));
    await assert.rejects(
      checkWeave({ weave, code: [STORES] }),
      /- stores: there is no resource \/notes, known are \[\/tasks\]/,
    );
  });
  it("must have every function of a store", async () => {
    await assert.rejects(
      codeOf([join(CODE, "half-store.ts")]),
      /the store of \/notes lacks the functions \[create, read, update, delete, snapshotOf\]/,
    );
  });
  it("take no part in a scenario, which begins with an empty application", async () => {
    const folder = folderOf({ ...NOTES_WITHOUT_HOOK, "scenarios.yaml": EMPTY_AT_FIRST });
    const options = { weave: join(folder, "weave.yaml"), scenarios: join(folder, "scenarios.yaml") };
    assert.deepEqual(await playedScenariosOf({ ...options, code: [STORES] }), [
      { scenario: "It starts empty" },
    ]);
  });
});
