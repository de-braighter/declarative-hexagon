/** A text of JSON as it is read, sign by sign. */
export interface Reader {
  readonly text: string;
  place: number;
}

export class UnreadableJson extends Error {}

const WHITE_SPACE = /[ \t\n\r]*/y;

export const skipWhiteSpace = (reader: Reader): void => {
  WHITE_SPACE.lastIndex = reader.place;
  WHITE_SPACE.exec(reader.text);
  reader.place = WHITE_SPACE.lastIndex;
};

export const refuse = (): never => {
  throw new UnreadableJson("Invalid JSON object");
};

/** Whether another entry follows the separator; the end closes the list or object, and anything else refuses. */
export const isNextOf = (reader: Reader, separator: string, end: string): boolean => {
  skipWhiteSpace(reader);
  const sign = reader.text[reader.place];
  reader.place += 1;
  if (sign !== separator && sign !== end) {
    refuse();
  }
  return sign === separator;
};
