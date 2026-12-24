import { readFileSync } from "node:fs";
import { asciiDomainOf } from "./idn.ts";

/** The lists of top-level domains of Apache's `DomainValidator`, as networknt 1.5.9 ships it, by their kind. */
const TopLevelKind = {
  infrastructure: "infrastructure",
  generic: "generic",
  country: "country",
  local: "local",
} as const;
type TopLevelKind = (typeof TopLevelKind)[keyof typeof TopLevelKind];

const LIST_FILE = new URL("./top-level-domains.txt", import.meta.url);

/** The domains of each kind, read once from the file that copies the lists of the Java source. */
const domainsByKind: ReadonlyMap<string, ReadonlySet<string>> = new Map(
  readFileSync(LIST_FILE, "utf8")
    .trim()
    .split("\n")
    .map((line) => line.split(": "))
    .map(([kind = "", domains = ""]) => [kind, new Set(domains.split(" "))]),
);

const isListed = (kind: TopLevelKind, domain: string): boolean =>
  domainsByKind.get(kind)?.has(domain) ?? false;

const MOST_DOMAIN_LENGTH = 253;
const LABEL = "[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?";
const TOP_LABEL = "[A-Za-z](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?";
const DOMAIN_NAME = new RegExp(`^(?:${LABEL}\\.)+(${TOP_LABEL})\\.?$`);
const HOSTNAME = new RegExp(`^(?:${LABEL})$`);

/** Whether a name is a top-level domain, as `isValidTld` asks with local ones allowed: in ASCII, lower case, no dot first. */
export const isTopLevelDomain = (name: string): boolean => {
  const key = asciiDomainOf(name).toLowerCase().replace(/^\./, "");
  return [TopLevelKind.local, TopLevelKind.infrastructure, TopLevelKind.generic, TopLevelKind.country].some(
    (kind) => isListed(kind, key),
  );
};

/**
 * Whether a domain is valid, as Apache's `DomainValidator.isValid` judges it with local names allowed: labels of
 * letters, digits and hyphens with a known top-level domain, or a single label, such as `localhost`.
 */
export const isDomain = (domain: string): boolean => {
  const ascii = asciiDomainOf(domain);
  if (ascii.length > MOST_DOMAIN_LENGTH) {
    return false;
  }
  const topLevel = DOMAIN_NAME.exec(ascii)?.[1];
  return topLevel === undefined ? HOSTNAME.test(ascii) : isTopLevelDomain(topLevel);
};
