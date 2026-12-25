import assert from "node:assert/strict";
import { randomUUID } from "node:crypto";
import { readFileSync } from "node:fs";
import { describe, it } from "node:test";
import { fileURLToPath } from "node:url";
import pg from "pg";
import { isTlsPreferred, postgresAddressOf, withSchemaOf } from "../src/address.ts";
import { transactionsOf } from "../src/index.ts";
import { isObject, type Json, stepsOf } from "./chunk-store-json.ts";
import { ChunkStoreRun } from "./chunk-store-steps.ts";

const CASES = fileURLToPath(new URL("../../../conformance/chunk-store/", import.meta.url));
/** The address of a PostgreSQL to run the cases on; without it they do not run, as the Java build's do not. */
const ADDRESS = process.env.POSTGRES_URL;

const read = (file: string): Json => JSON.parse(readFileSync(`${CASES}${file}`, "utf8"));

const listOf = (json: Json, member: string): readonly Json[] => {
  const value = memberOf(json, member) ?? json;
  if (!Array.isArray(value)) {
    throw new TypeError(`malformed file: expected a list ${member}`);
  }
  return value;
};

const memberOf = (json: Json | undefined, member: string): Json | undefined =>
  isObject(json) ? json[member] : undefined;

/** A schema of its own for one case, so that no case sees another's tables. */
const poolOf = async (address: string): Promise<pg.Pool> => {
  const given = postgresAddressOf(address);
  // A test server offers no TLS, which an address that only prefers it may do without.
  const parsed = isTlsPreferred(given) ? { ...given, config: { ...given.config, ssl: false } } : given;
  const schema = `test_${randomUUID().replaceAll("-", "")}`;
  const client = new pg.Client(parsed.config);
  await client.connect();
  await client.query(`create schema ${schema}`);
  await client.end();
  return new pg.Pool(withSchemaOf(parsed, schema).config);
};

describe("the stores of chunks on PostgreSQL answer the shared cases", {
  skip: ADDRESS === undefined,
}, () => {
  const cases = listOf(read("cases.json"), "cases");
  const answers = listOf(read("answers.json"), "answers");
  cases.forEach((testCase, position) => {
    it(String(memberOf(testCase, "name")), async () => {
      const pool = await poolOf(ADDRESS ?? "");
      const run = new ChunkStoreRun(transactionsOf(pool));
      try {
        const answered: Json[] = [];
        for (const step of stepsOf(memberOf(testCase, "steps"))) {
          answered.push(await run.answerOf(step));
        }
        assert.deepEqual(answered, memberOf(answers[position], "steps"));
      } finally {
        await pool.end();
      }
    });
  });
});
