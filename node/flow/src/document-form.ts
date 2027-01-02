import type { JsonObject } from "@de-braighter/hexagon-core";

/** One item of a resource as it is sent in a form beside JSON. */
export interface WrittenDocument {
  /** The media type with its parameters. */
  readonly contentType: string;
  /** What the answer says beside its type. */
  readonly headers: Readonly<Record<string, string>>;
  readonly content: string | Uint8Array;
}

/** A form beside JSON in which a caller may ask for one item of a resource, such as a page of HTML. */
export interface DocumentForm {
  /** What a caller names in Accept, in small letters and without a parameter. */
  readonly mediaType: string;
  /** Whether this item has the form; without it every item has it. */
  readonly isOf?: (item: JsonObject) => boolean;
  readonly writtenOf: (item: JsonObject) => WrittenDocument | Promise<WrittenDocument>;
}
