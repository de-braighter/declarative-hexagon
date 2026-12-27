import { HttpStatus, Problem } from "@de-braighter/hexagon-flow";
import { parsedUriOf } from "@de-braighter/hexagon-schemas";
import { FetchSite, Header, type Request, RequestMethod } from "./request.ts";
import type { SignIn } from "./sign-in.ts";

/** The methods that change nothing, so that any site may send them. */
const SAFE_METHODS: ReadonlySet<string> = new Set(Object.values(RequestMethod));

/** What a browser says of the site a request comes from, in Sec-Fetch-Site, when it is this application. */
const OWN_SITES: ReadonlySet<string> = new Set(Object.values(FetchSite));

/** The authority of an origin, such as localhost:8080 of http://localhost:8080, as java.net.URI reads it. */
const AUTHORITY = /^[A-Za-z][A-Za-z0-9+.-]*:\/\/([^/?#]*)/;

/**
 * Keeps other web sites from using the browser of a person to change something here. A browser says where a
 * request comes from. A program that is not a browser says nothing, and is let through as long as it brings no
 * cookie, since a cookie may be somebody's sign-in. Without a sign-in nobody is signed in by a cookie.
 */
export const checkOrigin = (request: Request, signIn: SignIn | undefined): void => {
  if (SAFE_METHODS.has(request.method)) {
    return;
  }
  const site = request.headers.get(Header.fetchSite);
  const origin = request.headers.get(Header.origin);
  if (!isOwn(request, site, origin, signIn)) {
    throw new Problem(HttpStatus.forbidden, "Only a page of this application may change something here");
  }
};

/**
 * Keeps other web sites out of a door, whatever the method: a door changes what a request asks it to, so only a
 * program, which says nothing of its site, or a page of this application may come in, as Java's Origin.checkProgram.
 */
export const checkProgram = (request: Request, signIn: SignIn | undefined): void => {
  const site = request.headers.get(Header.fetchSite);
  const origin = request.headers.get(Header.origin);
  const isOwnSite = site === undefined || OWN_SITES.has(site);
  if (!isOwnSite || (origin !== undefined && !isSameOrigin(request, origin, signIn))) {
    throw new Problem(HttpStatus.forbidden, "Only a program or a page of this application may come in here");
  }
};

const isOwn = (
  request: Request,
  site: string | undefined,
  origin: string | undefined,
  signIn: SignIn | undefined,
): boolean => {
  if (site !== undefined) {
    return OWN_SITES.has(site);
  }
  if (origin === undefined) {
    return signIn === undefined || !request.headers.has(Header.cookie);
  }
  return isSameOrigin(request, origin, signIn);
};

/** The public address, where the sign-in knows it, also says whether the page came over https. */
const isSameOrigin = (request: Request, origin: string, signIn: SignIn | undefined): boolean =>
  signIn?.address === undefined
    ? isSameAuthority(origin, request.headers.get(Header.host))
    : origin.toLowerCase() === signIn.address.toLowerCase();

/** An origin that java.net.URI refuses names no authority, as Java's URI.create throws for it. */
const isSameAuthority = (origin: string, host: string | undefined): boolean => {
  const authority = parsedUriOf(origin) === undefined ? undefined : AUTHORITY.exec(origin)?.[1];
  return (
    authority !== undefined &&
    authority !== "" &&
    host !== undefined &&
    authority.toLowerCase() === host.toLowerCase()
  );
};
