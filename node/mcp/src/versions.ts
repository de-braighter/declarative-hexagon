import { isObject, type JsonObject, memberOf, textAt } from "@de-braighter/hexagon-core";
import { decodedNameOf } from "./encoded-name.ts";
import { ErrorCode, Refused } from "./refused.ts";

/** The version of 2026-07-28, which says everything in each request. */
export const MODERN = "2026-07-28";
/** The versions before it, which open with a request of their own; the latest first, offered to whoever asks for one that nobody knows. */
export const LEGACY: readonly string[] = ["2025-11-25", "2025-06-18"];
export const VERSIONS: readonly string[] = [MODERN, ...LEGACY];
/** The prefix of the names that the protocol keeps for itself in _meta. */
export const META = "io.modelcontextprotocol/";

/** The headers of the protocol, as a request names them in small letters. */
export const McpHeader = {
  version: "mcp-protocol-version",
  method: "mcp-method",
  name: "mcp-name",
} as const;
export type McpHeader = (typeof McpHeader)[keyof typeof McpHeader];

/** The version that a request speaks. What stands in the headers and in the body has to be the same, as in Java. */
export const versionOf = (headers: ReadonlyMap<string, string>, message: JsonObject): string => {
  const header = headers.get(McpHeader.version);
  const meta = memberOf(memberOf(message, "params"), "_meta");
  const named = memberOf(meta, `${META}protocolVersion`);
  const said = typeof named === "string" ? named : undefined;
  if (said !== undefined && header !== undefined && said !== header) {
    throw mismatchOf("The header MCP-Protocol-Version and the request name different versions");
  }
  const version = said ?? header ?? LEGACY[LEGACY.length - 1] ?? MODERN;
  if (!VERSIONS.includes(version)) {
    throw new Refused(400, ErrorCode.unsupportedVersion, "This version of the protocol is not supported", {
      requested: version,
      supported: VERSIONS,
    });
  }
  // The protocol defines no headers for a notification.
  if (version !== MODERN || memberOf(message, "id") === undefined) {
    return version;
  }
  checkModern(headers, message, said, isObject(memberOf(meta, `${META}clientCapabilities`)));
  return version;
};

const checkModern = (
  headers: ReadonlyMap<string, string>,
  message: JsonObject,
  said: string | undefined,
  isCapable: boolean,
): void => {
  if (said === undefined || !isCapable) {
    throw new Refused(
      400,
      ErrorCode.wrongParameters,
      "The request has to name its version and the capabilities of the client in _meta",
    );
  }
  if (!headers.has(McpHeader.version)) {
    throw mismatchOf("The header MCP-Protocol-Version is missing");
  }
  const method = textAt(message, "method");
  if (method !== headers.get(McpHeader.method)) {
    throw mismatchOf("The header Mcp-Method must name the method of the request");
  }
  const name = textAt(memberOf(message, "params"), "name");
  if (method === "tools/call" && name !== decodedNameOf(headers.get(McpHeader.name))) {
    throw mismatchOf("The header Mcp-Name must name the tool of the request");
  }
};

const mismatchOf = (message: string): Refused => new Refused(400, ErrorCode.headerMismatch, message);
