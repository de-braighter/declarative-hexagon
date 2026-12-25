import { createCipheriv, createDecipheriv, randomBytes } from "node:crypto";
import { Charset } from "./charset.ts";

const CIPHER = "aes-256-gcm";
const KEY_BYTES = 32;
const TAG_BYTES = 16;
const VECTOR_BYTES = 12;
const END_BYTES = 8;

/**
 * Gives a text away so that it can be neither read nor changed, and comes back only for a while, as Java's Sealed.
 * So the one who asks has to keep it, and many who ask cost no memory here. The key lives as long as this process.
 */
export interface Sealed {
  readonly seal: (text: string) => string;
  /** Undefined if it is not from here, was changed or has taken too long. */
  readonly open: (sealed: string | undefined) => string | undefined;
}

/** @param lifeMilliseconds how long a sealed text can be opened */
export const sealedOf = (lifeMilliseconds: number, now: () => number = Date.now): Sealed => {
  const key = randomBytes(KEY_BYTES);
  return {
    seal: (text) => {
      const vector = randomBytes(VECTOR_BYTES);
      const end = Buffer.alloc(END_BYTES);
      end.writeBigInt64BE(BigInt(now() + lifeMilliseconds));
      const cipher = createCipheriv(CIPHER, key, vector);
      const closed = Buffer.concat([
        cipher.update(Buffer.concat([end, Buffer.from(text, Charset.utf8)])),
        cipher.final(),
      ]);
      return Buffer.concat([vector, closed, cipher.getAuthTag()]).toString(Charset.base64url);
    },
    open: (sealed) => (sealed === undefined ? undefined : openedOf(key, sealed, now())),
  };
};

/** Java's decoder of base64url takes only its own signs, with padding where it belongs. */
const BASE64_URL = /^(?:[A-Za-z0-9_-]{4})*(?:[A-Za-z0-9_-]{2}(?:==)?|[A-Za-z0-9_-]{3}=?)?$/;

const openedOf = (key: Buffer, sealed: string, now: number): string | undefined => {
  if (!BASE64_URL.test(sealed)) {
    return undefined;
  }
  const all = Buffer.from(sealed, Charset.base64url);
  if (all.length < VECTOR_BYTES + TAG_BYTES + END_BYTES) {
    return undefined;
  }
  try {
    const decipher = createDecipheriv(CIPHER, key, all.subarray(0, VECTOR_BYTES));
    decipher.setAuthTag(all.subarray(all.length - TAG_BYTES));
    const plain = Buffer.concat([
      decipher.update(all.subarray(VECTOR_BYTES, all.length - TAG_BYTES)),
      decipher.final(),
    ]);
    return plain.readBigInt64BE() <= BigInt(now)
      ? undefined
      : plain.subarray(END_BYTES).toString(Charset.utf8);
  } catch {
    // A text that was changed, or sealed by another start, fails its tag.
    return undefined;
  }
};
