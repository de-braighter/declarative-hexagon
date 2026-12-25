import { DatabaseVariable, type PostgresAddress, withSchemaOf } from "./address.ts";
import { isAnswerOfDatabase, oneConnectionOf, type Query, type Report } from "./connections.ts";
import { preparationFailureOf } from "./database-words.ts";

/** PostgreSQL cuts off a longer name, without a word; Java counts the name of a schema in bytes of UTF-8. */
const LONGEST_NAME = 63;
const SCHEMA_MISSING = `The schema that ${DatabaseVariable.address} names is not there. Make it first`;

/**
 * The address of a part, as the Java build gives it (Database.part): the same database, in the schema named after
 * the schema of the address and the part, such as test-library, which is there afterwards. A part does not know
 * that it is a part, so nothing of it may stand among the tables of the others.
 * @param part such as library, or lending.library for a part of a part
 */
export const partAddressOf = async (
  address: PostgresAddress,
  part: string,
  report: Report,
): Promise<PostgresAddress> => {
  const connection = await oneConnectionOf(address, report).catch(failed);
  try {
    return withSchemaOf(address, await partSchemaOf(connection.query, part));
  } catch (error) {
    throw isAnswerOfDatabase(error) ? preparationFailureOf(error) : error;
  } finally {
    await connection.end().catch(() => undefined);
  }
};

const partSchemaOf = async (query: Query, part: string): Promise<string> => {
  const [row] = await query("select current_schema() as schema");
  const current = row?.schema;
  if (typeof current !== "string") {
    throw new Error(SCHEMA_MISSING);
  }
  const schema = `${current}-${part}`;
  if (Buffer.byteLength(schema) > LONGEST_NAME) {
    throw new Error(`PostgreSQL has no room for the name of the schema ${schema}`);
  }
  // Whoever may not make a schema can still use one that is there.
  if (await isThere(query, schema)) {
    return schema;
  }
  try {
    await query(`create schema "${schema.replaceAll('"', '""')}"`);
  } catch (error) {
    // Another instance of the application may have been faster.
    if (!(await isThere(query, schema))) {
      throw error;
    }
  }
  return schema;
};

const isThere = async (query: Query, schema: string): Promise<boolean> =>
  (await query("select 1 from pg_namespace where nspname = $1", [schema])).length > 0;

const failed = (error: unknown): never => {
  throw preparationFailureOf(error);
};
