import { type Json, type JsonObject, objectOfMembers } from "@de-braighter/hexagon-core";
import { LEGACY, META, VERSIONS } from "./versions.ts";

/** The methods that the door answers, as the protocol names them. */
export const McpMethod = {
  toolsList: "tools/list",
  toolsCall: "tools/call",
  discover: "server/discover",
  initialize: "initialize",
  ping: "ping",
} as const;
export type McpMethod = (typeof McpMethod)[keyof typeof McpMethod];

/** The tools change only with the application, but what a person may do can change at any time. */
export const KEEP_TOOLS = 60_000;
const PRIVATE = "private";

/** Who answers, as Java's door names itself. */
export const serverOf = (): JsonObject =>
  objectOfMembers([
    ["name", "declarative-hexagon"],
    ["version", "0.2.10"],
  ]);

const capabilities = (): Json => objectOfMembers([["tools", {}]]);

/** What the door can do and which versions it speaks, for the version of 2026-07-28. */
export const discoverOf = (): readonly (readonly [string, Json])[] => [
  ["capabilities", capabilities()],
  ["supportedVersions", VERSIONS],
  ["ttlMs", KEEP_TOOLS],
  ["cacheScope", PRIVATE],
];

/** The answer to the request with which a client of a version before opens. */
export const initializeOf = (asked: string): readonly (readonly [string, Json])[] => [
  ["protocolVersion", LEGACY.includes(asked) ? asked : (LEGACY[0] ?? asked)],
  ["capabilities", capabilities()],
  ["serverInfo", serverOf()],
];

/** How long a client may keep a list, and for whom, in the version of 2026-07-28. */
export const keptOf = (): readonly (readonly [string, Json])[] => [
  ["ttlMs", KEEP_TOOLS],
  ["cacheScope", PRIVATE],
];

/** What the version of 2026-07-28 adds to every result: that it is whole, and who answers. */
export const modernOf = (members: readonly (readonly [string, Json])[]): JsonObject =>
  objectOfMembers([
    ...members,
    ["resultType", "complete"],
    ["_meta", objectOfMembers([[`${META}serverInfo`, serverOf()]])],
  ]);
