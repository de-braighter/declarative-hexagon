/** Where the broker is and who the application is for it. No message repeats the password. */
export interface NatsAddress {
  /** The servers of one cluster, each as host or host:port. */
  readonly servers: readonly string[];
  readonly isEncrypted: boolean;
  readonly user?: string;
  readonly password?: string;
}

/** The variables of the environment that name a broker. */
export const BrokerVariable = {
  address: "BROKER_URL",
  user: "BROKER_USER",
  password: "BROKER_PASSWORD",
} as const;
export type BrokerVariable = (typeof BrokerVariable)[keyof typeof BrokerVariable];

const HOST = String.raw`(?:[A-Za-z0-9._-]+|\[[0-9A-Fa-f:]+\])(?::\d{1,5})?`;
/** One server, or those of one cluster with commas between them, all of them encrypted or none. */
const ADDRESS = new RegExp(String.raw`^(nats|tls)://${HOST}(?:,\1://${HOST})*$`);
const ENCRYPTED = "tls://";

/** The broker that the environment names, or undefined where it names none. An incomplete one is a mistake. */
export const natsAddressOf = (
  environment: Readonly<Record<string, string | undefined>>,
): NatsAddress | undefined => {
  const address = environment[BrokerVariable.address] ?? "";
  const user = environment[BrokerVariable.user];
  const password = environment[BrokerVariable.password];
  if (address === "") {
    if (user !== undefined || password !== undefined) {
      throw new Error(`There are settings for a broker, but ${BrokerVariable.address} is missing`);
    }
    return undefined;
  }
  if (!ADDRESS.test(address)) {
    throw new Error(
      `${BrokerVariable.address} must be an address such as nats://broker.example:4222, or tls:// where it is encrypted, without a user and a path`,
    );
  }
  if ((user === undefined) !== (password === undefined)) {
    throw new Error(`${BrokerVariable.user} and ${BrokerVariable.password} belong together`);
  }
  return {
    servers: address.split(",").map((server) => server.slice(server.indexOf("//") + 2)),
    isEncrypted: address.startsWith(ENCRYPTED),
    ...(user === undefined ? {} : { user }),
    ...(password === undefined ? {} : { password }),
  };
};
