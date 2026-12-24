import { InvalidRule, require } from "./invalid.ts";
import { NumberText } from "./value.ts";

/** The deepest nesting of JSON that facts may hold, as Jackson's `maxNestingDepth` sets it in Java. */
export const MAX_JSON_DEPTH = 1000;

/** JSON as an order-keeping reader gives it: an object is a Map in the order of its text, a number its text. */
export type Json = null | boolean | string | NumberText | readonly Json[] | ReadonlyMap<string, Json>;

const NUMBER = /-?(?:0|[1-9][0-9]*)(?:\.[0-9]+)?(?:[eE][+-]?[0-9]+)?/y;
// biome-ignore lint/suspicious/noControlCharactersInRegex: JSON refuses a raw control character in a string.
const STRING = /"(?:[^"\\\u0000-\u001f]|\\(?:["\\/bfnrt]|u[0-9a-fA-F]{4}))*"/y;
const SPACE = /[ \t\n\r]*/y;
const LITERALS: ReadonlyMap<string, Json> = new Map<string, Json>([
  ["true", true],
  ["false", false],
  ["null", null],
]);

/** Reads one JSON text from its start, keeping the order of every object's members. */
class JsonReader {
  private position = 0;
  private readonly text: string;

  constructor(text: string) {
    this.text = text;
  }

  document(): Json {
    const value = this.value(0);
    this.skipSpace();
    require(this.position === this.text.length, `unexpected text at ${this.position}`);
    return value;
  }

  private value(depth: number): Json {
    this.skipSpace();
    const first = this.text[this.position];
    if (first === "{") {
      return this.object(depth + 1);
    }
    if (first === "[") {
      return this.array(depth + 1);
    }
    if (first === '"') {
      return this.string();
    }
    return this.scalar();
  }

  private scalar(): Json {
    for (const [word, value] of LITERALS) {
      if (this.text.startsWith(word, this.position)) {
        this.position += word.length;
        return value;
      }
    }
    return new NumberText(this.match(NUMBER, "a JSON value"));
  }

  private string(): string {
    // JSON.parse decodes the escapes of one matched string exactly, lone surrogates included.
    return JSON.parse(this.match(STRING, "a JSON string")) as string;
  }

  private array(depth: number): readonly Json[] {
    this.open(depth);
    const items: Json[] = [];
    if (this.isClosedBy("]")) {
      return items;
    }
    do {
      items.push(this.value(depth));
    } while (this.isFollowedBy(","));
    require(this.isClosedBy("]"), `expected ] at ${this.position}`);
    return items;
  }

  private object(depth: number): ReadonlyMap<string, Json> {
    this.open(depth);
    const members = new Map<string, Json>();
    if (this.isClosedBy("}")) {
      return members;
    }
    do {
      this.skipSpace();
      const name = this.string();
      require(this.isFollowedBy(":"), `expected : at ${this.position}`);
      members.set(name, this.value(depth));
    } while (this.isFollowedBy(","));
    require(this.isClosedBy("}"), `expected } at ${this.position}`);
    return members;
  }

  /** Takes the sign that opens a container, which counts as one level, as Jackson counts it. */
  private open(depth: number): void {
    require(depth <= MAX_JSON_DEPTH, `JSON nested beyond ${MAX_JSON_DEPTH} levels`);
    this.position += 1;
  }

  /** Whether the next sign after white space is this one; it is taken if so. */
  private isFollowedBy(sign: string): boolean {
    this.skipSpace();
    const isThere = this.text[this.position] === sign;
    this.position += isThere ? 1 : 0;
    return isThere;
  }

  private isClosedBy(sign: string): boolean {
    return this.isFollowedBy(sign);
  }

  private skipSpace(): void {
    this.match(SPACE, "white space");
  }

  private match(pattern: RegExp, what: string): string {
    pattern.lastIndex = this.position;
    const found = pattern.exec(this.text);
    if (found === null) {
      throw new InvalidRule(`expected ${what} at ${this.position}`);
    }
    this.position += found[0].length;
    return found[0];
  }
}

/** Reads JSON text in order: a number keeps every digit of its text, and an object the order of its members. */
export const jsonOf = (text: string): Json => new JsonReader(text).document();
