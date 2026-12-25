/**
 * The simple names of the Java exceptions that the Java build throws for a failed sign-in. Its log names the
 * failure by them alone, so the Node.js build names the same failure by the same name.
 */
export const JavaException = {
  parse: "ParseException",
  illegalArgument: "IllegalArgumentException",
  badJwt: "BadJWTException",
  badJws: "BadJWSException",
  badJose: "BadJOSEException",
  jose: "JOSEException",
  keySetRetrieval: "JWKSetRetrievalException",
  keySetParse: "JWKSetParseException",
  rateLimitReached: "RateLimitReachedException",
  io: "IOException",
  connect: "ConnectException",
  unknownHost: "UnknownHostException",
  socketTimeout: "SocketTimeoutException",
} as const;
export type JavaException = (typeof JavaException)[keyof typeof JavaException];

/** A failure that the Java build throws as the named exception; the detail is for whoever reads the code. */
export class JavaFailure extends Error {
  readonly javaName: JavaException;

  constructor(javaName: JavaException, detail: string) {
    super(`${javaName}: ${detail}`);
    this.javaName = javaName;
  }
}

/** Throws the failure, as a function so it may stand where a value is expected. */
export const fail = (javaName: JavaException, detail: string): never => {
  throw new JavaFailure(javaName, detail);
};

/** How Java's HttpURLConnection names a failure of the network that fetch names by the code of its cause. */
const NETWORK_FAILURES: Readonly<Record<string, JavaException>> = {
  ECONNREFUSED: JavaException.connect,
  ENOTFOUND: JavaException.unknownHost,
  EAI_AGAIN: JavaException.unknownHost,
};
const TIMEOUT = "TimeoutError";

/** The name that the Java build logs for what was thrown; a failure of the network is an IOException there. */
export const javaNameOf = (error: unknown): JavaException => {
  if (error instanceof JavaFailure) {
    return error.javaName;
  }
  if (error instanceof Error && error.name === TIMEOUT) {
    return JavaException.socketTimeout;
  }
  const cause: unknown = error instanceof Error ? error.cause : undefined;
  const code = cause instanceof Error && "code" in cause ? String(cause.code) : "";
  return NETWORK_FAILURES[code] ?? JavaException.io;
};
