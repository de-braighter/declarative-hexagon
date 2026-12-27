import { parsedUriOf } from "@de-braighter/hexagon-schemas";
import type { Environment } from "./start-variables.ts";

// Number alone would take "", "1e3" and "0x50" for numbers, so only digits pass.
const DIGITS = /^\d{1,9}$/;

/** The whole number of a variable, or undefined where it is not set or wrong. */
export const numberOf = (
  environment: Environment,
  name: string,
  most: number,
  problems: string[],
): number | undefined => {
  const text = environment[name];
  if (text === undefined) {
    return undefined;
  }
  if (!DIGITS.test(text) || Number(text) > most) {
    problems.push(`${name} must be a whole number from 0 to ${most}`);
    return undefined;
  }
  return Number(text);
};

/** The word of a variable, which must be one of the known ones, or undefined where it is not set or wrong. */
export const wordOf = <Word extends string>(
  environment: Environment,
  name: string,
  words: readonly Word[],
  problems: string[],
): Word | undefined => {
  const text = environment[name];
  const word = words.find((known) => known === text);
  if (text !== undefined && word === undefined) {
    problems.push(`${name} must be ${words.join(" or ")}`);
  }
  return word;
};

const WEB_SCHEMES: readonly (string | undefined)[] = ["http", "https"];

/** The words why the text is no public address, or undefined where it is one. */
export const addressProblemOf = (name: string, text: string): string | undefined => {
  const uri = parsedUriOf(text);
  const isBare =
    uri?.host !== undefined &&
    uri.userInfo === undefined &&
    WEB_SCHEMES.includes(uri.scheme) &&
    text === `${uri.scheme}://${uri.authority}` &&
    !text.includes("%");
  return isBare ? undefined : `${name} must be an address without a path, such as https://shop.example`;
};
