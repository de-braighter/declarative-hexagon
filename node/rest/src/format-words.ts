/** The words that networknt gives a format, where it gives words of its own. */
const FORMAT_WORDS: ReadonlyMap<string, string> = new Map([
  ["date", "RFC 3339 full-date"],
  ["date-time", "RFC 3339 date-time"],
  ["time", "RFC 3339 time"],
  ["duration", "ISO 8601 duration"],
  ["email", "RFC 5321 Mailbox"],
  ["ipv4", "RFC 2673 IP address"],
  ["ipv6", "RFC 4291 IP address"],
  ["uri", "RFC 3986 URI"],
  ["uri-reference", "RFC 3986 URI-reference"],
  ["uri-template", "RFC 6570 URI Template"],
  ["uuid", "RFC 4122 UUID"],
  ["hostname", "RFC 1123 host name"],
  ["json-pointer", "RFC 6901 JSON Pointer"],
  ["relative-json-pointer", "IETF Relative JSON Pointer"],
]);

export const formatWordsOf = (format: string): string => {
  const words = FORMAT_WORDS.get(format);
  return `does not match the ${format} pattern${words === undefined ? "" : ` must be a valid ${words}`}`;
};
