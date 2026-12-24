import { require } from "./invalid.ts";
import { Rational } from "./rational.ts";
import { isList, type Value } from "./value.ts";

/** The tags of the exact encoding, as Java's ExactValues writes them, after a leading version byte of 1. */
const Tag = { empty: 0, no: 1, yes: 2, number: 3, text: 4, list: 5, record: 6 } as const;
const VERSION = 1;
const BYTES_PER_COUNT = 4;
const BYTES_PER_CODE_UNIT = 2;
const INTEGER = /^-?[0-9]+$/;

/** The bytes of an exact text as they are written, one after another. */
class Writer {
  readonly bytes: number[] = [VERSION];

  count(count: number): void {
    this.bytes.push((count >>> 24) & 0xff, (count >>> 16) & 0xff, (count >>> 8) & 0xff, count & 0xff);
  }

  text(text: string): void {
    this.count(text.length);
    for (let position = 0; position < text.length; position += 1) {
      const unit = text.charCodeAt(position);
      this.bytes.push(unit >> 8, unit & 0xff);
    }
  }
}

function writeRecord(writer: Writer, record: ReadonlyMap<string, Value>): void {
  writer.bytes.push(Tag.record);
  writer.count(record.size);
  for (const key of [...record.keys()].sort()) {
    writer.text(key);
    writeValue(writer, record.get(key) ?? null);
  }
}

function writeList(writer: Writer, list: readonly Value[]): void {
  writer.bytes.push(Tag.list);
  writer.count(list.length);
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
    writer.text(value.numerator.toString());
    writer.text(value.denominator.toString());
  } else if (typeof value === "string") {
    writer.bytes.push(Tag.text);
    writer.text(value);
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

/** Reads the exact encoding back, refusing any text that `exactTextOf` would not write. */
class Reader {
  private position = 0;
  private readonly bytes: Buffer;

  constructor(bytes: Buffer) {
    this.bytes = bytes;
  }

  get available(): number {
    return this.bytes.length - this.position;
  }

  byte(): number {
    require(this.available >= 1, "invalid checkpoint data");
    const byte = this.bytes.readUInt8(this.position);
    this.position += 1;
    return byte;
  }

  count(): number {
    require(this.available >= BYTES_PER_COUNT, "invalid checkpoint data");
    const count = this.bytes.readInt32BE(this.position);
    this.position += BYTES_PER_COUNT;
    require(count >= 0 && count <= this.available, "invalid checkpoint length");
    return count;
  }

  text(): string {
    const count = this.count();
    require(count <= Math.floor(this.available / BYTES_PER_CODE_UNIT), "invalid checkpoint string length");
    let text = "";
    for (let index = 0; index < count; index += 1) {
      text += String.fromCharCode(this.bytes.readUInt16BE(this.position + index * BYTES_PER_CODE_UNIT));
    }
    this.position += count * BYTES_PER_CODE_UNIT;
    return text;
  }
}

function recordRead(reader: Reader): Value {
  const count = reader.count();
  const fields = new Map<string, Value>();
  let previous: string | null = null;
  for (let index = 0; index < count; index += 1) {
    const key = reader.text();
    require(!fields.has(key), "duplicate checkpoint member");
    require(previous === null || previous < key, "noncanonical checkpoint member order");
    fields.set(key, valueRead(reader));
    previous = key;
  }
  return fields;
}

function integerOf(text: string): bigint {
  require(INTEGER.test(text), "invalid checkpoint number");
  return BigInt(text);
}

function valueRead(reader: Reader): Value {
  const tag = reader.byte();
  const readers: Record<number, () => Value> = {
    [Tag.empty]: () => null,
    [Tag.no]: () => false,
    [Tag.yes]: () => true,
    [Tag.number]: () => new Rational(integerOf(reader.text()), integerOf(reader.text())),
    [Tag.text]: () => reader.text(),
    [Tag.list]: () => Array.from({ length: reader.count() }, () => valueRead(reader)),
    [Tag.record]: () => recordRead(reader),
  };
  const read = readers[tag];
  require(read !== undefined, "unknown checkpoint value");
  return read();
}

/**
 * The value of an exact text, as Java's ExactValues.decode reads it. Only the text that `exactTextOf` writes
 * of the value is read, so a lenient base64, a number not in lowest terms or an unsorted record is refused.
 */
export function valueOfExactText(text: string): Value {
  const reader = new Reader(Buffer.from(text, "base64"));
  require(reader.byte() === VERSION, "unknown checkpoint encoding");
  const value = valueRead(reader);
  require(reader.available === 0, "trailing checkpoint data");
  require(exactTextOf(value) === text, "noncanonical checkpoint data");
  return value;
}
