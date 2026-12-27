import { textOfEscapes } from "@de-braighter/hexagon-rest";
import { parsedUriOf } from "@de-braighter/hexagon-schemas";
import { formOf } from "./token-exchange.ts";

/**
 * Where the browser of a person goes at the provider, to sign in or to leave, as Java's ProviderAddress writes it:
 * the endpoint without its query and fragment, the parameters of its query that this application does not set,
 * as written, then the parameters of this application in their order.
 */
export const providerAddressOf = (endpoint: string, fields: Readonly<Record<string, string>>): string => {
  const end = Math.min(...["?", "#"].map((sign) => endpoint.indexOf(sign)).filter((place) => place >= 0));
  const base = Number.isFinite(end) ? endpoint.slice(0, end) : endpoint;
  const query = parsedUriOf(endpoint)?.query;
  const kept = (query ?? "").split("&").filter((part) => part !== "" && !(nameOf(part) in fields));
  return `${base}?${[...kept, formOf(fields)].join("&")}`;
};

/** The name of a parameter, decoded as Java's URLDecoder decodes it; one that cannot be decoded stays as written. */
const nameOf = (part: string): string => {
  const name = part.includes("=") ? part.slice(0, part.indexOf("=")) : part;
  try {
    return textOfEscapes(name, true);
  } catch {
    return name;
  }
};
