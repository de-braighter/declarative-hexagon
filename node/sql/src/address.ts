import type { ClientConfig } from "pg";

/** The environment variables that name the database, as the Java build reads them. */
export const DatabaseVariable = {
  address: "DATABASE_URL",
  user: "DATABASE_USER",
  password: "DATABASE_PASSWORD",
} as const;
export type DatabaseVariable = (typeof DatabaseVariable)[keyof typeof DatabaseVariable];

export const POSTGRESQL_PREFIX = "jdbc:postgresql:";

/** Where the JDBC driver of PostgreSQL connects when the address names no host or port. */
const DEFAULT_HOST = "localhost";
const DEFAULT_PORT = 5432;

/** jdbc:postgresql://host[:port]/database?settings, or jdbc:postgresql:database on the host of this machine. */
const WITH_HOST = /^\/\/(\[[0-9A-Fa-f:.]+\]|[^/:?,[\]]+)(?::([0-9]+))?\/([^?]*)(?:\?(.*))?$/s;
const WITHOUT_HOST = /^([^/?][^?]*)(?:\?(.*))?$/s;

/** The settings of a JDBC address that this build gives to the driver of Node.js, as pgjdbc means them. */
const Setting = {
  user: "user",
  password: "password",
  currentSchema: "currentSchema",
  ssl: "ssl",
  sslmode: "sslmode",
  applicationName: "ApplicationName",
} as const;

const KNOWN_SETTINGS: ReadonlySet<string> = new Set(Object.values(Setting));

/** What pgjdbc's sslmode asks for, in the words of the driver of Node.js. */
const SSL_BY_MODE: ReadonlyMap<string, ClientConfig["ssl"]> = new Map<string, ClientConfig["ssl"]>([
  ["disable", false],
  ["allow", false],
  ["prefer", false],
  ["require", { rejectUnauthorized: false }],
  ["verify-ca", { rejectUnauthorized: true, checkServerIdentity: () => undefined }],
  ["verify-full", { rejectUnauthorized: true }],
]);

/** A connection to PostgreSQL, and the schema that the address names, if any. */
export interface PostgresAddress {
  readonly config: ClientConfig;
  readonly schema?: string;
}

/**
 * The connection that a JDBC address of PostgreSQL names. Throws for an address that pgjdbc would not read, and for
 * a setting that the driver of Node.js does not read alike. No message repeats the address, which may hold a password.
 */
export const postgresAddressOf = (address: string, user?: string, password?: string): PostgresAddress => {
  const rest = address.slice(POSTGRESQL_PREFIX.length);
  const withHost = WITH_HOST.exec(rest);
  const withoutHost = withHost === null ? WITHOUT_HOST.exec(rest) : null;
  if (withHost === null && withoutHost === null) {
    throw unreadable();
  }
  const settings = settingsOf(withHost?.[4] ?? withoutHost?.[2] ?? "");
  const database = decodedOf(withHost?.[3] ?? withoutHost?.[1] ?? "");
  const host = withHost?.[1]?.replace(/^\[|\]$/g, "") ?? DEFAULT_HOST;
  const config: ClientConfig = {
    host,
    port: withHost?.[2] === undefined ? DEFAULT_PORT : Number(withHost[2]),
    database,
    ...optionalOf("user", user ?? settings.get(Setting.user)),
    ...optionalOf("password", password ?? settings.get(Setting.password)),
    ...optionalOf("application_name", settings.get(Setting.applicationName)),
    ...sslOf(settings),
  };
  const schema = settings.get(Setting.currentSchema);
  return schema === undefined ? { config } : { config, schema };
};

const unreadable = (): Error =>
  new Error(
    `${DatabaseVariable.address} is no address that the driver of PostgreSQL understands. It looks like ${POSTGRESQL_PREFIX}//host/name`,
  );

const settingsOf = (query: string): ReadonlyMap<string, string> => {
  const settings = new Map<string, string>();
  for (const pair of query.split("&").filter((one) => one !== "")) {
    const [name = "", value = ""] = pair.split(/=(.*)/s);
    if (!KNOWN_SETTINGS.has(name)) {
      throw new Error(
        `${DatabaseVariable.address} names the setting '${name}', which the Node.js build does not read`,
      );
    }
    settings.set(name, decodedOf(value));
  }
  return settings;
};

const decodedOf = (text: string): string => {
  try {
    return decodeURIComponent(text);
  } catch {
    throw unreadable();
  }
};

const optionalOf = (name: string, value: string | undefined): Partial<ClientConfig> =>
  value === undefined ? {} : { [name]: value };

/** pgjdbc asks for TLS with ssl=true as with sslmode=verify-full, unless sslmode says otherwise. */
const sslOf = (settings: ReadonlyMap<string, string>): Partial<ClientConfig> => {
  const mode =
    settings.get(Setting.sslmode) ?? (settings.get(Setting.ssl) === "true" ? "verify-full" : undefined);
  if (mode === undefined) {
    return {};
  }
  const ssl = SSL_BY_MODE.get(mode);
  if (ssl === undefined) {
    throw new Error(
      `${DatabaseVariable.address} names the sslmode '${mode}', which the driver of PostgreSQL does not know`,
    );
  }
  return { ssl };
};
