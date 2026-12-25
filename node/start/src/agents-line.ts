import { MCP_PATH } from "@de-braighter/hexagon-mcp";
import { bearerOf, type InventedPersons } from "./invented-persons.ts";

/**
 * Where agents find the door and how they act for a person, as the Java build's line says it: at the public
 * address of a sign-in at a provider, with an access token of the provider, or with the key of invented persons.
 */
export const agentsLineOf = (
  served: string,
  publicAddress: string | undefined,
  persons: InventedPersons | undefined,
): string => {
  const door = `${(publicAddress ?? served).replace(/\/$/, "")}${MCP_PATH}`;
  if (persons !== undefined) {
    return `Agents find their tools at ${door}, and act for a person with the header Authorization: ${bearerOf(persons, "NAME")}`;
  }
  const how =
    publicAddress === undefined
      ? ""
      : ", and act for a person with an access token of the provider for this address";
  return `Agents find their tools at ${door}${how}`;
};
