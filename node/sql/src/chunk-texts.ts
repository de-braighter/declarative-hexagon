import { ChunkRefusal } from "@de-braighter/hexagon-chunks";

/** The most digits of a price before and after its point, as Java's ChunkTransactions bounds them. */
const MOST_PRICE_DIGITS = 1_000n;
/** A decimal as Java's BigDecimal reads it: a sign, digits with a point, an exponent. */
const DECIMAL = /^[+-]?(\d*)(?:\.(\d*))?(?:[eE]([+-]?\d+))?$/;
const NUL = "\u0000";

/**
 * The text, if both databases keep it as it is: PostgreSQL holds no NUL, and pgjdbc writes a lone surrogate as a
 * question mark where the driver of Node.js writes U+FFFD. Both builds refuse such a text, so they store alike.
 */
export const plainTextOf = (text: string): string => {
  if (text.includes(NUL) || !text.isWellFormed()) {
    throw new ChunkRefusal("malformed text");
  }
  return text;
};

/** The price, if it is a decimal that both databases hold exactly, as Java's ChunkTransactions bounds it. */
export const checkedPriceOf = (price: string): string => {
  const parts = DECIMAL.exec(price);
  const whole = parts?.[1] ?? "";
  const fraction = parts?.[2] ?? "";
  if (parts === null || whole.length + fraction.length === 0) {
    throw new ChunkRefusal("invalid price");
  }
  const scale = BigInt(fraction.length) - BigInt(parts[3] ?? "0");
  const precision = BigInt((whole + fraction).replace(/^0+(?=.)/, "").length);
  if (scale > MOST_PRICE_DIGITS || precision - scale > MOST_PRICE_DIGITS) {
    throw new ChunkRefusal("invalid price");
  }
  return price;
};
