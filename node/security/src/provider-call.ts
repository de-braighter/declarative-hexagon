import { fetchAddressOf } from "./fetch-address.ts";

/** How long Java's HttpURLConnection waits for a connection, and then for each read of an answer. */
export const TIMEOUT_MILLISECONDS = 5_000;
/** How often HttpURLConnection follows a redirect before it gives up, its default of http.maxRedirects. */
const MAX_REDIRECTS = 20;
/**
 * The statuses that HttpURLConnection follows to another address: 300 to 307, except 304 and 306; never 308. It
 * follows 305 too, through the proxy that the answer names, which fetch cannot, so 305 is not followed here.
 */
const FOLLOWED: ReadonlySet<number> = new Set([300, 301, 302, 303, 307]);
/** The headers that HttpURLConnection leaves out when a redirect leads to another host or port. */
const OWN_TO_ITS_DESTINATION: readonly string[] = ["authorization", "cookie", "cookie2"];
const KEEPS_ITS_METHOD = 307;
const GET = "GET";
const POST = "POST";
const TIMEOUT = "TimeoutError";

/** What a call of the provider sends. */
export interface Call {
  readonly method?: string;
  readonly headers?: Readonly<Record<string, string>>;
  readonly body?: string;
  /** The most bytes the answer may hold, as Nimbus's DefaultResourceRetriever bounds it. */
  readonly limit?: number;
}

/** What the provider answered, its body read whole. */
export interface Answered {
  readonly status: number;
  readonly headers: Headers;
  readonly body: Uint8Array;
}

/** An answer larger than the call allows, named by the words of Nimbus's BoundedInputStream. */
export class TooLarge extends Error {
  override readonly name = "TooLarge";
}

/** A provider that redirects more often than HttpURLConnection follows, in the words of its ProtocolException. */
export class TooManyRedirects extends Error {
  override readonly name = "TooManyRedirects";
}

/**
 * Calls the provider as Java's HttpURLConnection does: it follows a redirect only of the statuses it follows and
 * within one protocol, it waits a time for the answer and again for each read of it, and it stops reading past the
 * limit, so a provider cannot fill the memory.
 */
export const answerOf = (address: string, call: Call = {}): Promise<Answered> =>
  answerFollowing(address, call, 0);

/** Java counts the redirects it followed, and gives up at the last one it may follow, so it sends 20 requests. */
const answerFollowing = async (address: string, call: Call, redirects: number): Promise<Answered> => {
  const answered = await answerOnce(address, call);
  if (!("next" in answered)) {
    return answered;
  }
  const next = answered.next;
  if (redirects + 1 >= MAX_REDIRECTS) {
    throw new TooManyRedirects(`Server redirected too many times (${MAX_REDIRECTS})`);
  }
  return answerFollowing(next.address, next.call, redirects + 1);
};

interface Target {
  readonly address: string;
  readonly call: Call;
}

interface Redirected {
  readonly next: Target;
}

const redirectOf = (address: string, call: Call, answer: Response): Target | undefined => {
  const location = answer.headers.get("location");
  // HttpURLConnection follows no Location that it cannot read as an address, and answers the redirect itself.
  if (!FOLLOWED.has(answer.status) || location === null || !URL.canParse(location, address)) {
    return undefined;
  }
  const next = new URL(location, address);
  const own = new URL(address);
  if (next.protocol !== own.protocol) {
    return undefined;
  }
  const isPostKept = answer.status === KEEPS_ITS_METHOD || (call.method ?? GET) !== POST;
  const kept = isPostKept ? call : asGetOf(call);
  return { address: next.href, call: next.host === own.host ? kept : withoutOwnHeadersOf(kept) };
};

/** HttpURLConnection sends a POST that a 300 to 303 redirects again as a GET, without its body and its headers. */
const asGetOf = (call: Call): Call => ({
  ...(call.limit === undefined ? {} : { limit: call.limit }),
  method: GET,
});

const withoutOwnHeadersOf = (call: Call): Call => {
  const isKept = ([name]: readonly [string, string]): boolean =>
    !OWN_TO_ITS_DESTINATION.includes(name.toLowerCase());
  return { ...call, headers: Object.fromEntries(Object.entries(call.headers ?? {}).filter(isKept)) };
};

/** One request; the body of a redirect that is followed is never read, as Java disconnects before it. */
const answerOnce = async (address: string, call: Call): Promise<Answered | Redirected> => {
  const patience = new Patience();
  try {
    const answer = await fetch(fetchAddressOf(address), {
      ...(call.method === undefined ? {} : { method: call.method }),
      ...(call.headers === undefined ? {} : { headers: call.headers }),
      ...(call.body === undefined ? {} : { body: call.body }),
      redirect: "manual",
      signal: patience.signal,
    });
    patience.renew();
    const next = redirectOf(address, call, answer);
    if (next !== undefined) {
      await answer.body?.cancel();
      return { next };
    }
    const body = await bodyOf(answer, patience, call.limit);
    return { status: answer.status, headers: answer.headers, body };
  } finally {
    patience.end();
  }
};

const bodyOf = async (
  answer: Response,
  patience: Patience,
  limit: number | undefined,
): Promise<Uint8Array> => {
  const collected = new Collected(patience, limit);
  const reader = answer.body?.getReader();
  for (let read = await reader?.read(); read !== undefined && !read.done; read = await reader?.read()) {
    collected.add(read.value);
  }
  return Buffer.concat(collected.chunks);
};

/** The chunks of an answer as they come, refused past the limit; each one renews the patience. */
class Collected {
  readonly chunks: Uint8Array[] = [];
  readonly #patience: Patience;
  readonly #limit: number | undefined;
  #size = 0;

  constructor(patience: Patience, limit: number | undefined) {
    this.#patience = patience;
    this.#limit = limit;
  }

  add(chunk: Uint8Array): void {
    this.#size += chunk.byteLength;
    if (this.#limit !== undefined && this.#size >= this.#limit) {
      this.#patience.end();
      throw new TooLarge(`Exceeded configured input limit of ${this.#limit} bytes`);
    }
    this.chunks.push(chunk);
    this.#patience.renew();
  }
}

/** A timer that aborts the call when the provider is silent for the timeout, and starts again at each read. */
class Patience {
  readonly #controller = new AbortController();
  #timer: ReturnType<typeof setTimeout> | undefined;

  constructor() {
    this.renew();
  }

  get signal(): AbortSignal {
    return this.#controller.signal;
  }

  renew(): void {
    clearTimeout(this.#timer);
    this.#timer = setTimeout(this.#lose, TIMEOUT_MILLISECONDS);
  }

  readonly #lose = (): void => {
    this.#controller.abort(new DOMException("Read timed out", TIMEOUT));
  };

  end(): void {
    clearTimeout(this.#timer);
    this.#controller.abort();
  }
}
