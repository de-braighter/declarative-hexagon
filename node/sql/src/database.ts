import { DatabaseVariable, POSTGRESQL_PREFIX, type PostgresAddress, postgresAddressOf } from "./address.ts";

/** Where an application keeps its data: what the Java build reads from the environment (Database.of). */
export const DatabaseKind = { memory: "memory", postgresql: "postgresql" } as const;
export type DatabaseKind = (typeof DatabaseKind)[keyof typeof DatabaseKind];

export type Database =
  | { readonly kind: typeof DatabaseKind.memory }
  | { readonly kind: typeof DatabaseKind.postgresql; readonly address: PostgresAddress };

/** The word that names the database in memory, which a JDBC address of H2 in memory names too. */
const MEMORY_WORD = "memory";
const MEMORY_PREFIX = "jdbc:h2:mem:";
const FILE_PREFIX = "jdbc:h2:file:";
const PREFIXES = [MEMORY_PREFIX, FILE_PREFIX, POSTGRESQL_PREFIX] as const;

/** What String.isBlank of Java takes for blank: Character.isWhitespace, which leaves out the spaces that do not break. */
const JAVA_SPACES: ReadonlySet<number> = new Set([
  0x09, 0x0a, 0x0b, 0x0c, 0x0d, 0x1c, 0x1d, 0x1e, 0x1f, 0x20, 0x1680, 0x2000, 0x2001, 0x2002, 0x2003, 0x2004,
  0x2005, 0x2006, 0x2008, 0x2009, 0x200a, 0x2028, 0x2029, 0x205f, 0x3000,
]);

const isBlank = (text: string): boolean =>
  [...text].every((character) => JAVA_SPACES.has(character.charCodeAt(0)));

/**
 * The database that the environment names, or the one in memory, with the Java build's words for an address it
 * refuses. A file of H2 is refused too, since H2 has no driver for Node.js. No message repeats the address.
 */
/** @param signsIn whether real persons use the application. Nobody should lose their data by an oversight */
export const databaseOf = (
  environment: Readonly<Record<string, string | undefined>>,
  signsIn = false,
): Database => {
  const address = environment[DatabaseVariable.address] ?? "";
  if (isBlank(address)) {
    if (
      environment[DatabaseVariable.user] !== undefined ||
      environment[DatabaseVariable.password] !== undefined
    ) {
      throw new Error(`There are settings for a database, but ${DatabaseVariable.address} is missing`);
    }
    if (signsIn) {
      throw new Error(
        `Persons sign in, but nothing says where their data goes. Name a database in ${DatabaseVariable.address}, or write ${DatabaseVariable.address}=${MEMORY_WORD} if it may be lost`,
      );
    }
    return { kind: DatabaseKind.memory };
  }
  if (address === MEMORY_WORD) {
    return { kind: DatabaseKind.memory };
  }
  refuseUnknown(address);
  if (address.startsWith(MEMORY_PREFIX)) {
    return { kind: DatabaseKind.memory };
  }
  if (address.startsWith(FILE_PREFIX)) {
    throw new Error(
      `${DatabaseVariable.address} names a file of H2, which the Node.js build cannot open. Name a database of PostgreSQL, or write ${DatabaseVariable.address}=${MEMORY_WORD}`,
    );
  }
  return {
    kind: DatabaseKind.postgresql,
    address: postgresAddressOf(
      address,
      environment[DatabaseVariable.user],
      environment[DatabaseVariable.password],
    ),
  };
};

/** The checks of the Java build's Database, in its order and its words. */
const refuseUnknown = (address: string): void => {
  if (!PREFIXES.some((prefix) => address.startsWith(prefix))) {
    throw new Error(
      `${DatabaseVariable.address} must start with ${FILE_PREFIX} or ${POSTGRESQL_PREFIX}, or be the word ${MEMORY_WORD}`,
    );
  }
  if (address.startsWith(POSTGRESQL_PREFIX) && (address.split("?", 1)[0] ?? "").includes("@")) {
    throw new Error(
      `${DatabaseVariable.address} must not hold a user before the host. Name them in ${DatabaseVariable.user} and ${DatabaseVariable.password}`,
    );
  }
  if (address.startsWith(FILE_PREFIX) && address.includes(";")) {
    throw new Error(
      `${DatabaseVariable.address} must be the path of a file only, without settings after a semicolon`,
    );
  }
};
