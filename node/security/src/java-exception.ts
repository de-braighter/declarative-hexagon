import { TooLarge, TooManyRedirects } from "./provider-call.ts";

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
  ssl: "SSLException",
  sslHandshake: "SSLHandshakeException",
  protocol: "ProtocolException",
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
/** The words of the same failures, as the Java build's refusal of a start quotes them. */
const NETWORK_MESSAGES: Readonly<Partial<Record<JavaException, string>>> = {
  [JavaException.connect]: "Connection refused (connect failed)",
  [JavaException.ssl]: "Unsupported or unrecognized SSL message",
  [JavaException.socketTimeout]: "Read timed out",
};
const TIMEOUT = "TimeoutError";
/** A peer that speaks no TLS, which Java's SSLSocket finds before any handshake. */
const NO_TLS_CODE = /^(?:ERR_SSL_WRONG_VERSION_NUMBER|ERR_SSL_PACKET_LENGTH_TOO_LONG|EPROTO)$/;
/** A handshake that failed, such as a certificate that is not trusted or names another host. */
const HANDSHAKE_CODE = /^(?:ERR_SSL_|ERR_TLS_|CERT_|DEPTH_ZERO_|SELF_SIGNED_|UNABLE_TO_|HOSTNAME_)/;

/** The name that the Java build logs for what was thrown; a failure of the network is an IOException there. */
export const javaNameOf = (error: unknown): JavaException => {
  if (error instanceof JavaFailure) {
    return error.javaName;
  }
  if (error instanceof TooManyRedirects) {
    return JavaException.protocol;
  }
  if (error instanceof Error && error.name === TIMEOUT) {
    return JavaException.socketTimeout;
  }
  return networkNameOf(causeCodeOf(error));
};

const networkNameOf = (code: string): JavaException => {
  if (NO_TLS_CODE.test(code)) {
    return JavaException.ssl;
  }
  return HANDSHAKE_CODE.test(code)
    ? JavaException.sslHandshake
    : (NETWORK_FAILURES[code] ?? JavaException.io);
};

/** The message of what was thrown, in Java's words where it is a failure of the network that Java names alike. */
export const javaMessageOf = (error: unknown): string => {
  const own = error instanceof Error ? error.message : String(error);
  if (error instanceof JavaFailure || error instanceof TooManyRedirects || error instanceof TooLarge) {
    return own;
  }
  return NETWORK_MESSAGES[javaNameOf(error)] ?? own;
};

const causeCodeOf = (error: unknown): string => {
  const cause: unknown = error instanceof Error ? error.cause : undefined;
  return cause instanceof Error && "code" in cause ? String(cause.code) : "";
};
