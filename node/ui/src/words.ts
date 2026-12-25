/** A small letter or a digit before a capital, where a name such as bookId becomes two words. */
const LOWER_BEFORE_CAPITAL = /([a-z0-9])([A-Z])/g;
const DASHES = /[-_]/g;

/** The name as a person reads it: bookId becomes Book id, leave-requests becomes Leave requests. */
export const wordsOf = (name: string): string => {
  const text = name.replace(LOWER_BEFORE_CAPITAL, "$1 $2").replace(DASHES, " ").toLowerCase();
  const first = text.codePointAt(0);
  if (first === undefined) {
    return text;
  }
  // The whole first sign in capitals, as Java's build writes it too: ß becomes SS.
  const length = String.fromCodePoint(first).length;
  return text.slice(0, length).toUpperCase() + text.slice(length);
};

/** Java's `.` of a pattern matches anything but these line terminators. */
const NOT_A_TERMINATOR = "[^\\n\\r\\u0085\\u2028\\u2029]";
/** Java's `$` matches at the end, and before a line terminator that ends the text. */
const JAVA_END = "(?=(?:\\r\\n|[\\n\\r\\u0085\\u2028\\u2029])?$)";
const ID_AT_THE_END = new RegExp(`(?<=${NOT_A_TERMINATOR})Id${JAVA_END}`);

/** The name of a property that holds the id of another item, without its Id: customerId becomes customer. */
export const withoutIdOf = (name: string): string => name.replace(ID_AT_THE_END, "");
