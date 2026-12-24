// How a locale writes a number and a day. The table is data, the same for every implementation,
// so that no text of a document follows the locale data of the runtime that happens to build it.
// schema/document-locales.json is its source; `npm run locales` writes the copy that lies here.
import table from "./locale-forms.json" with { type: "json" };

/**
 * `digits` are the ten digits from zero. `first` is the size of the group before the decimal
 * point and `next` that of each group before it. A number is grouped once the digits before its
 * first group are `least` at least. A percentage has group sizes of its own, since some locales
 * group it in another way. `day` holds {d}, {m} and {y} where the day, the month and the year stand.
 */
export type LocaleForm = {
  digits: string;
  group: string;
  decimal: string;
  first: number;
  next: number;
  least: number;
  minus: string;
  percent: string;
  percentEnd: string;
  percentFirst: number;
  percentNext: number;
  percentLeast: number;
  day: string;
};

const TAG = /^[A-Za-z]{2,3}(-[A-Za-z0-9]{1,8})*$/;
const formsByName: Readonly<Record<string, LocaleForm>> = table.forms;
const namesByLocale: Readonly<Record<string, string>> = table.locales;

/** The form of the tag, or of the nearest tag without its last part that the table holds. */
function knownFormOf(tag: string): LocaleForm | undefined {
  const name = namesByLocale[tag];
  if (name !== undefined) {
    return formsByName[name];
  }
  const cut = tag.lastIndexOf("-");
  return cut < 0 ? undefined : knownFormOf(tag.slice(0, cut));
}

/**
 * The form of a locale. A text that is no language tag is refused, and so is a language that the
 * table does not hold, since no runtime may fill the gap with data of its own.
 */
export function formOfLocale(locale: string): LocaleForm {
  if (!TAG.test(locale)) {
    throw new Error(`theme: locale "${locale}" is not a language tag`);
  }
  const form = knownFormOf(locale.toLowerCase());
  if (form === undefined) {
    throw new Error(`theme: locale "${locale}" is not among the locales that a document can be written in`);
  }
  return form;
}
