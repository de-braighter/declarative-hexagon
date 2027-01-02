import type { Contents } from "@de-braighter/hexagon-flow";
import type { Query } from "./connections.ts";

/** The contents of the files of every resource, which both builds share, each under the id of its item. */
const FILES = '"__hexagon_files"';

export const makeFileTable = async (query: Query): Promise<void> => {
  await query(`create table if not exists ${FILES} (id varchar primary key, content bytea)`);
};

/** Removes the contents of the files whose items a table holds, before the table goes. */
export const forgetFilesOf = async (query: Query, table: string, idColumn: string): Promise<void> => {
  await query(`delete from ${FILES} where id in (select ${idColumn}::varchar from ${table})`);
};

export const sqlContentsOf = (query: Query): Contents => ({
  keep: async (id, content) => {
    await query(`insert into ${FILES} (id, content) values ($1, $2)`, [id, content]);
  },
  of: async (id) => {
    const [found] = await query(`select content from ${FILES} where id = $1`, [id]);
    return found?.content instanceof Uint8Array ? found.content : undefined;
  },
  forget: async (id) => {
    await query(`delete from ${FILES} where id = $1`, [id]);
  },
});
