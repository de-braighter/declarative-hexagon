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

/** The ports that pgjdbc reads in an address. */
const LEAST_PORT = 1;
const MOST_PORT = 65535;

/** TLS that checks nothing of the server, which is what pgjdbc's require and prefer ask for. */
const UNCHECKED_TLS = { rejectUnauthorized: false } as const;

/** The sslmode of pgjdbc when an address names none: TLS where the server offers it. */
const PREFER = "prefer";

/** What pgjdbc's sslmode asks for, in the words of the driver of Node.js. */
const SSL_BY_MODE: ReadonlyMap<string, ClientConfig["ssl"]> = new Map<string, ClientConfig["ssl"]>([
  ["disable", false],
  ["allow", false],
  [PREFER, UNCHECKED_TLS],
  ["require", UNCHECKED_TLS],
  ["verify-ca", { rejectUnauthorized: true, checkServerIdentity: () => undefined }],
  ["verify-full", { rejectUnauthorized: true }],
]);

/**
 * A connection to PostgreSQL, with the sslmode of pgjdbc that it stands for and the schema that the address names.
 * With sslmode prefer a server without TLS is to be reached without it; the driver of Node.js cannot fall back by
 * itself.
 */
export interface PostgresAddress {
  readonly config: ClientConfig;
  readonly sslMode: string;
  /** currentSchema as the address writes it, which PostgreSQL reads as a list; the exact name for a part. */
  readonly schema?: string;
}

/** Whether a server that offers no TLS is reached without it. */
export const isTlsPreferred = (address: PostgresAddress): boolean => address.sslMode === PREFER;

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
  const mode = sslModeOf(settings);
  const config: ClientConfig = {
    host,
    port: portOf(withHost?.[2]),
    database,
    ...optionalOf("user", user ?? settings.get(Setting.user)),
    ...optionalOf("password", password ?? settings.get(Setting.password)),
    ...optionalOf("application_name", settings.get(Setting.applicationName)),
    ...optionalOf("options", searchPathOptionOf(settings.get(Setting.currentSchema))),
    ssl: sslOf(mode),
  };
  const schema = settings.get(Setting.currentSchema);
  return schema === undefined ? { config, sslMode: mode } : { config, sslMode: mode, schema };
};

/**
 * The same address in another schema, which the Java build sets with setSchema of pgjdbc: in quotes, so the
 * schema is the one of that name exactly.
 */
export const withSchemaOf = (address: PostgresAddress, schema: string): PostgresAddress => ({
  ...address,
  config: { ...address.config, options: searchPathOf(`"${schema.replaceAll('"', '""')}"`) },
  schema,
});

const portOf = (text: string | undefined): number => {
  const port = text === undefined ? DEFAULT_PORT : Number(text);
  if (port < LEAST_PORT || port > MOST_PORT) {
    throw unreadable();
  }
  return port;
};

/**
 * pgjdbc hands currentSchema to the server unchanged as the setting search_path of the start of a connection, so
 * PostgreSQL folds a name without quotes to lower case and reads a list. The option of the start does the same;
 * it only needs white space and a backslash escaped.
 */
const searchPathOptionOf = (schema: string | undefined): string | undefined =>
  schema === undefined ? undefined : searchPathOf(schema);

/** PostgreSQL splits the options of a start at any white space, so each one and a backslash are escaped. */
const searchPathOf = (schemas: string): string => `-c search_path=${schemas.replace(/[\\\s]/g, "\\$&")}`;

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

/** pgjdbc decodes an address as a form of HTML: a plus stands for a space. */
const decodedOf = (text: string): string => {
  try {
    return decodeURIComponent(text.replaceAll("+", " "));
  } catch {
    throw unreadable();
  }
};

const optionalOf = (name: string, value: string | undefined): Partial<ClientConfig> =>
  value === undefined ? {} : { [name]: value };

/**
 * The sslmode that pgjdbc takes: the one that the address names, else verify-full when ssl is true or empty, else
 * prefer.
 */
const sslModeOf = (settings: ReadonlyMap<string, string>): string => {
  const ssl = settings.get(Setting.ssl);
  return settings.get(Setting.sslmode) ?? (ssl === "true" || ssl === "" ? "verify-full" : PREFER);
};

const sslOf = (mode: string): ClientConfig["ssl"] => {
  const ssl = SSL_BY_MODE.get(mode);
  if (ssl === undefined) {
    throw new Error(
      `${DatabaseVariable.address} names the sslmode '${mode}', which the driver of PostgreSQL does not know`,
    );
  }
  return ssl;
};
