/**
 * The signs that a ui.yaml must not hold, judged on its whole text, the same way in every build. Readers of YAML 1.1 and
 * 1.2 read these apart, or refuse them in one place and not in another: a sign outside the printable set of YAML, a tab,
 * a line break other than LF or CR LF, a directive and a mark that ends a document. Java's UiSigns holds the same rule.
 */
const SIGNS_APART = /[^\n\r\x20-\x7E\u00A0-\u2027\u202A-\uD7FF\uE000-\uFFFD\u{10000}-\u{10FFFF}]|\r(?!\n)/u;
const LINES_APART = /^(?:%|\.\.\.(?: |$))/m;

/** Whether the text holds a sign, a line break or a line that the readers of YAML read apart. */
export const holdsSignsApart = (text: string): boolean => SIGNS_APART.test(text) || LINES_APART.test(text);
