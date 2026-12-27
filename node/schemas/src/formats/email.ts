import { isDomain, isTopLevelDomain } from "./domain.ts";
import { isInetAddress } from "./inet-address.ts";
import { BY_CODE_POINTS, JavaClass, wholeOf } from "./java-text.ts";
import type { FormatTest } from "./patterns.ts";

const { anyButLineEnd, control } = JavaClass;
const BLANKS = JavaClass.space.slice(1, -1);

/** The signs of Apache's `EmailValidator` that a user name may hold only escaped or quoted. */
const SPECIAL_SIGNS = `${control}()<>@,;:'\\\\".\\[\\]`;
const VALID_SIGN = `(\\\\${anyButLineEnd})|[^${BLANKS}${SPECIAL_SIGNS}]`;
const QUOTED_USER = '("(\\\\"|[^"])*")';
const WORD = `((${VALID_SIGN}|')+|${QUOTED_USER})`;

const USER = wholeOf(`${WORD}(\\.${WORD})*`, BY_CODE_POINTS);
const DOMAIN_IN_BRACKETS = wholeOf(`\\[(${anyButLineEnd}*)\\]`, BY_CODE_POINTS);
const MOST_USER_LENGTH = 64;
const IPV6_TAG = "IPv6:";

/** networknt's pattern of the split at the `@`; it stays the definition, and the tests compare `atOf` with it. */
export const EMAIL_PATTERN = wholeOf(`(${anyButLineEnd}+)@(${JavaClass.notSpace}+)`, BY_CODE_POINTS);
const LINE_END = /[\n\r\u0085\u2028\u2029]/;
const BLANKS_OF_JAVA = new Set([" ", "\t", "\n", "\u000B", "\f", "\r"]);

/** The place of the last of Java's blanks in a text, or -1. */
const lastBlankOf = (text: string): number => {
  let place = text.length - 1;
  while (place >= 0 && !BLANKS_OF_JAVA.has(text.charAt(place))) {
    place -= 1;
  }
  return place;
};

/**
 * The place of the `@` that networknt's pattern `^(.+)@(\S+)$` splits a text at, or -1: the last `@` with a user
 * before it that holds no line end and a domain after it that holds no blank. It is found here without the
 * pattern, which backtracks for a time that grows with the square of a text of many `@`.
 */
export const atOf = (text: string): number => {
  const firstLineEnd = text.search(LINE_END);
  const lastBlank = lastBlankOf(text);
  const latest = Math.min(firstLineEnd === -1 ? text.length : firstLineEnd, text.length - 2);
  const at = latest < 0 ? -1 : text.lastIndexOf("@", latest);
  return at > 0 && at > lastBlank ? at : -1;
};

const isUser = (user: string): boolean => user.length <= MOST_USER_LENGTH && USER.test(user);

/**
 * Whether the part after the `@` is a domain, as networknt's `IPv6AwareEmailValidator` judges it: an address in
 * brackets, also one tagged `IPv6:`, or a domain name, with local names and a bare top-level domain allowed.
 */
const isEmailDomain = (domain: string): boolean => {
  const untagged = domain.startsWith(`[${IPV6_TAG}`) ? domain.replaceAll(IPV6_TAG, "") : domain;
  const address = DOMAIN_IN_BRACKETS.exec(untagged)?.[1];
  if (address !== undefined) {
    return isInetAddress(address);
  }
  return isDomain(untagged) || (!untagged.startsWith(".") && isTopLevelDomain(untagged));
};

/** Whether a text is an email address, as networknt 1.5.9 judges it through Apache's `EmailValidator(true, true)`. */
export const isEmail: FormatTest = (text) => {
  if (text.endsWith(".")) {
    return false;
  }
  const at = atOf(text);
  return at > 0 && isUser(text.slice(0, at)) && isEmailDomain(text.slice(at + 1));
};
