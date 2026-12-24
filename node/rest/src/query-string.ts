import { type JsonObject, objectOfMembers } from "@de-braighter/hexagon-core";
import { invalidProblemOf } from "@de-braighter/hexagon-flow";
import { textOfEscapes } from "./url-decoding.ts";

/** The parameters of a query string by name, each a text, as java.net.URLDecoder decodes them. */
export const queryOf = (query: string | undefined): JsonObject => {
  const members: (readonly [string, string])[] = [];
  for (const pair of (query ?? "").split("&")) {
    if (pair === "") {
      continue;
    }
    const equals = pair.indexOf("=");
    const name = textOfEscapes(equals < 0 ? pair : pair.slice(0, equals), true);
    if (members.some(([known]) => known === name)) {
      throw invalidProblemOf(`'${name}' is given more than once`);
    }
    members.push([name, equals < 0 ? "" : textOfEscapes(pair.slice(equals + 1), true)]);
  }
  return objectOfMembers(members);
};
