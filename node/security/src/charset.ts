/** The encodings that the sign-in writes and reads bytes in, as Node.js names them. */
export const Charset = {
  utf8: "utf8",
  base64: "base64",
  base64url: "base64url",
} as const satisfies Record<string, BufferEncoding>;
export type Charset = (typeof Charset)[keyof typeof Charset];

/** The digests that the sign-in takes, as Node.js names them. */
export const Digest = { sha256: "sha256" } as const;
export type Digest = (typeof Digest)[keyof typeof Digest];
