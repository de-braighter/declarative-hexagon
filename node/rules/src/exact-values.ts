import { InvalidRule, require } from "./invalid.ts";
import { MAX_NUMBER_DIGITS, Rational } from "./rational.ts";
import { isList, type Value } from "./value.ts";

/** The tags of the exact encoding, as Java's ExactValues writes them, after a leading version byte of 1. */
const Tag = { empty: 0, no: 1, yes: 2, number: 3, text: 4, list: 5, record: 6 } as const;
const VERSION = 1;
const BYTES_PER_COUNT = 4;
const BYTES_PER_CODE_UNIT = 2;
const BITS_PER_BYTE = 8;
const BITS_PER_COUNT = BYTES_PER_COUNT * BITS_PER_BYTE;
const BYTE_MASK = 0xff;
const INTEGER = /^-?[0-9]+$/;
/** The lists and records that a checkpoint may nest, its own record counted; Jackson reads JSON to the same depth. */
export const MAX_CHECKPOINT_NESTING = 1_000;

/** The bytes of an exact text as they are written, one after another. */
class Writer {
  readonly bytes: number[] = [VERSION];

  writeCount(count: number): void {
    for (let shift = BITS_PER_COUNT - BITS_PER_BYTE; shift >= 0; shift -= BITS_PER_BYTE) {
      this.bytes.push((count >>> shift) & BYTE_MASK);
    }
  }

  writeText(text: string): void {
    this.writeCount(text.length);
    for (let position = 0; position < text.length; position += 1) {
      this.writeCodeUnit(text.charCodeAt(position));
    }
  }

  private writeCodeUnit(unit: number): void {
    this.bytes.push(unit >> BITS_PER_BYTE, unit & BYTE_MASK);
  }
}

function writeRecord(writer: Writer, record: ReadonlyMap<string, Value>): void {
  writer.bytes.push(Tag.record);
  writer.writeCount(record.size);
  for (const key of [...record.keys()].sort()) {
    writer.writeText(key);
    writeValue(writer, record.get(key) ?? null);
  }
}

function writeList(writer: Writer, list: readonly Value[]): void {
  writer.bytes.push(Tag.list);
  writer.writeCount(list.length);
  for (const item of list) {
    writeValue(writer, item);
  }
}

function writeValue(writer: Writer, value: Value): void {
  if (value === null) {
    writer.bytes.push(Tag.empty);
  } else if (typeof value === "boolean") {
    writer.bytes.push(value ? Tag.yes : Tag.no);
  } else if (value instanceof Rational) {
    writer.bytes.push(Tag.number);
    writer.writeText(value.numerator.toString());
    writer.writeText(value.denominator.toString());
  } else if (typeof value === "string") {
    writer.bytes.push(Tag.text);
    writer.writeText(value);
  } else if (isList(value)) {
    writeList(writer, value);
  } else {
    writeRecord(writer, value);
  }
}

/** The canonical text of a value: base64 of tagged bytes, record members sorted by UTF-16 code units. */
export function exactTextOf(value: Value): string {
  const writer = new Writer();
  writeValue(writer, value);
  return Buffer.from(writer.bytes).toString("base64");
}

/** Reads the bytes of the exact encoding one after another, refusing a count that the bytes cannot hold. */
class Reader {
  private position = 0;
  private readonly bytes: Buffer;

  constructor(bytes: Buffer) {
    this.bytes = bytes;
  }

  get available(): number {
    return this.bytes.length - this.position;
  }

  readByte(): number {
    require(this.available >= 1, "invalid checkpoint data");
    const byte = this.bytes.readUInt8(this.position);
    this.position += 1;
    return byte;
  }

  readCount(): number {
    require(this.available >= BYTES_PER_COUNT, "invalid checkpoint data");
    const count = this.bytes.readInt32BE(this.position);
    this.position += BYTES_PER_COUNT;
    require(count >= 0 && count <= this.available, "invalid checkpoint length");
    return count;
  }

  readText(): string {
    const count = this.readCount();
    require(count <= Math.floor(this.available / BYTES_PER_CODE_UNIT), "invalid checkpoint string length");
    let text = "";
    for (let index = 0; index < count; index += 1) {
      text += String.fromCharCode(this.bytes.readUInt16BE(this.position + index * BYTES_PER_CODE_UNIT));
    }
    this.position += count * BYTES_PER_CODE_UNIT;
    return text;
  }
}

function readRecord(reader: Reader, nesting: number): Value {
  const count = reader.readCount();
  const fields = new Map<string, Value>();
  let previous: string | null = null;
  for (let index = 0; index < count; index += 1) {
    const key = reader.readText();
    require(!fields.has(key), "duplicate checkpoint member");
    require(previous === null || previous < key, "noncanonical checkpoint member order");
    fields.set(key, readValue(reader, nesting));
    previous = key;
  }
  return fields;
}

function readList(reader: Reader, nesting: number): Value {
  const count = reader.readCount();
  const items: Value[] = [];
  for (let index = 0; index < count; index += 1) {
    items.push(readValue(reader, nesting));
  }
  return items;
}

/** A sign and the most digits of a number (BOUNDS.md, W1): a longer text is refused before it is read at all. */
const MAX_INTEGER_TEXT = MAX_NUMBER_DIGITS + 1;

function integerOf(text: string): bigint {
  // A crafted text of many digits would otherwise cost the reduction of the rational before the bound refuses it.
  require(text.length <= MAX_INTEGER_TEXT, `number beyond ${MAX_NUMBER_DIGITS} digits`);
  require(INTEGER.test(text), "invalid checkpoint number");
  return BigInt(text);
}

function readContainer(reader: Reader, tag: number, enclosing: number): Value {
  const nesting = enclosing + 1;
  require(nesting <= MAX_CHECKPOINT_NESTING, "checkpoint nested too deep");
  return tag === Tag.list ? readList(reader, nesting) : readRecord(reader, nesting);
}

/** Reads one value; `enclosing` counts the lists and records around it, so a deep text is refused, not overflowed. */
function readValue(reader: Reader, enclosing: number): Value {
  const tag = reader.readByte();
  switch (tag) {
    case Tag.empty:
      return null;
    case Tag.no:
      return false;
    case Tag.yes:
      return true;
    case Tag.number:
      return new Rational(integerOf(reader.readText()), integerOf(reader.readText()));
    case Tag.text:
      return reader.readText();
    case Tag.list:
    case Tag.record:
      return readContainer(reader, tag, enclosing);
    default:
      throw new InvalidRule("unknown checkpoint value");
  }
}

/**
 * The value of an exact text, as Java's ExactValues.decode reads it. Only the text that `exactTextOf` writes
 * of the value is read, so a lenient base64, a number not in lowest terms or an unsorted record is refused.
 */
export function valueOfExactText(text: string): Value {
  const reader = new Reader(Buffer.from(text, "base64"));
  require(reader.readByte() === VERSION, "unknown checkpoint encoding");
  const value = readValue(reader, 0);
  require(reader.available === 0, "trailing checkpoint data");
  require(exactTextOf(value) === text, "noncanonical checkpoint data");
  return value;
}
