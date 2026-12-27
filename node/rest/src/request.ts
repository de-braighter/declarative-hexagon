/** A request as the endpoint sees it, whatever server received it. */
export interface Request {
  /** In capital letters. */
  readonly method: string;
  /** The decoded path. */
  readonly path: string;
  /** The query string as it was sent, or absent. */
  readonly query?: string;
  /** The first value of each header, by its name in small letters. */
  readonly headers: ReadonlyMap<string, string>;
  readonly body: Uint8Array;
}

/** What the endpoint answers. A body is absent if there is none. */
export interface Answer {
  readonly status: number;
  readonly contentType?: string;
  readonly headers: Readonly<Record<string, string>>;
  readonly body?: string | Uint8Array;
}

/** The types of content that the endpoint answers with. */
export const ContentType = {
  json: "application/json",
  problem: "application/problem+json",
  html: "text/html",
} as const;

/** The methods of HTTP that the endpoint reads by name, as a request line writes them. */
export const RequestMethod = { get: "GET", head: "HEAD", options: "OPTIONS" } as const;
export type RequestMethod = (typeof RequestMethod)[keyof typeof RequestMethod];

/** What a browser says in Sec-Fetch-Site of the site that a request comes from. */
export const FetchSite = { sameOrigin: "same-origin", none: "none" } as const;
export type FetchSite = (typeof FetchSite)[keyof typeof FetchSite];
export type ContentType = (typeof ContentType)[keyof typeof ContentType];

/** The headers that the endpoint reads and writes, as HTTP names them. */
export const Header = {
  allow: "Allow",
  authorization: "authorization",
  cacheControl: "Cache-Control",
  contentSecurityPolicy: "Content-Security-Policy",
  contentType: "content-type",
  cookie: "cookie",
  eTag: "ETag",
  host: "host",
  ifMatch: "if-match",
  location: "Location",
  origin: "origin",
  fetchSite: "sec-fetch-site",
  totalCount: "X-Total-Count",
  noSniff: "X-Content-Type-Options",
  authenticate: "WWW-Authenticate",
  accept: "accept",
  vary: "Vary",
} as const;
export type Header = (typeof Header)[keyof typeof Header];

/** The body of an answer as text, for a caller that knows it is one, such as a test; empty without a body. */
export const bodyTextOf = (answer: Answer): string =>
  typeof answer.body === "string" ? answer.body : new TextDecoder().decode(answer.body ?? new Uint8Array());
