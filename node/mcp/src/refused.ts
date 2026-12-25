import type { Json } from "@de-braighter/hexagon-core";

/** The errors of JSON-RPC, and two of the protocol, as Java's door answers them. */
export const ErrorCode = {
  noJson: -32700,
  noRequest: -32600,
  noMethod: -32601,
  wrongParameters: -32602,
  headerMismatch: -32020,
  unsupportedVersion: -32022,
} as const;
export type ErrorCode = (typeof ErrorCode)[keyof typeof ErrorCode];

/** What an error of the protocol holds beside its code and message, such as the versions that are supported. */
export type ErrorData = Readonly<Record<string, Json>>;

/** Ends a request with an error of the protocol: the status of HTTP, and the error of JSON-RPC. */
export class Refused extends Error {
  readonly status: number;
  readonly code: ErrorCode;
  readonly data?: ErrorData;

  constructor(status: number, code: ErrorCode, message: string, data?: ErrorData) {
    super(message);
    this.name = "Refused";
    this.status = status;
    this.code = code;
    if (data !== undefined) {
      this.data = data;
    }
  }
}
