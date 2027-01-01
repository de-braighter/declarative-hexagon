import { randomUUID } from "node:crypto";
import pg from "pg";

/** The address of a PostgreSQL to run the cases on, as those of the messages have it. */
export const ADDRESS = process.env.POSTGRES_URL;

/** Gives the work a schema of its own, with its address and a look into its tables. */
export const inSchema = async (
  work: (address: string, texts: (sql: string) => Promise<readonly string[]>) => Promise<void>,
): Promise<void> => {
  const url = new URL((ADDRESS ?? "").replace(/^jdbc:/, ""));
  const schema = `test_${randomUUID().replaceAll("-", "")}`;
  const tables = new pg.Client({
    host: url.hostname,
    port: Number(url.port),
    database: url.pathname.slice(1),
    user: url.searchParams.get("user") ?? "postgres",
    password: url.searchParams.get("password") ?? undefined,
  });
  await tables.connect();
  await tables.query(`create schema ${schema}`);
  const texts = async (sql: string): Promise<readonly string[]> =>
    (await tables.query(sql.replaceAll("SCHEMA", schema))).rows.map(({ text }: { text: string }) => text);
  try {
    await work(`${ADDRESS}&currentSchema=${schema}`, texts);
  } finally {
    await tables.end();
  }
};
