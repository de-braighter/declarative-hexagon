import { InvalidRule, require } from "./invalid.ts";
import { Tag, type Token, tokensOf } from "./lexer.ts";

/** Reads the tokens of one expression in order. */
export class Cursor {
  private readonly tokens: readonly Token[];
  private position = 0;

  constructor(source: string) {
    this.tokens = tokensOf(source);
  }

  peek(): Token {
    const token = this.tokens[this.position];
    if (token === undefined) {
      throw new InvalidRule("expected an expression");
    }
    return token;
  }

  next(): Token {
    const token = this.peek();
    if (token.tag !== Tag.end) {
      this.position += 1;
    }
    return token;
  }

  /** Whether the next token is this name or symbol. */
  isAt(text: string): boolean {
    const token = this.peek();
    return (token.tag === Tag.name || token.tag === Tag.symbol) && token.text === text;
  }

  take(text: string): boolean {
    const isTaken = this.isAt(text);
    if (isTaken) {
      this.position += 1;
    }
    return isTaken;
  }

  expect(text: string): void {
    require(this.take(text), `expected '${text}'`);
  }

  isAtEnd(): boolean {
    return this.peek().tag === Tag.end;
  }
}
