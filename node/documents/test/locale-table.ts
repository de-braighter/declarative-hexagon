// Writes the table of the forms of the locales: schema/document-locales.json and its copy in
// src/. `npm run locales` runs it. It is run when the table shall follow a newer CLDR, and the
// diff of the table is then reviewed as a change of behaviour.
import { readFileSync, writeFileSync } from "node:fs";
import { fileURLToPath } from "node:url";
import type { LocaleForm } from "../src/locale-forms.ts";
import { writtenDay, writtenNumber, writtenPercent } from "../src/written.ts";
import { probedFormOf, probedTexts } from "./locale-probe.ts";

const at = (path: string): string => fileURLToPath(new URL(path, import.meta.url));
const TAGS = at("./locale-tags.txt");
const TARGETS = [at("../../../schema/document-locales.json"), at("../src/locale-forms.json")];
const TWO = { least: 2, most: 2 };
const WHOLE = { least: 0, most: 0 };
const NUMBERS = [
  0, 1, -1, 0.5, 12, 1234.5, 12345.678, -1234567.891, 1.005, 2.675, 999.995, 123456789012345.67,
];
const NUMBERS_BEYOND = [1e21, 1.2345678901234566e25, 0.000001, 4.35, 1e-7];
const SHARES = [0, 0.125, -0.5, 1, 0.9995, 12.3456, 0.00049];
const DAYS = ["2026-03-05", "2026-12-21", "0999-12-31", "9999-01-01"].map(
  (day) => new Date(`${day}T00:00:00Z`),
);

/** Where the table writes another text than the locale data it was read from. */
function differencesOf(locale: string, form: LocaleForm): string[] {
  const pairs: [string, string][] = [
    ...[...NUMBERS, ...NUMBERS_BEYOND].map((value): [string, string] => [
      writtenNumber(value, TWO, form),
      probedTexts.number(locale, value),
    ]),
    ...NUMBERS.map((value): [string, string] => [
      writtenNumber(value, WHOLE, form),
      probedTexts.whole(locale, value),
    ]),
    ...SHARES.map((share): [string, string] => [
      writtenPercent(share, 1, form),
      probedTexts.percent(locale, share),
    ]),
    ...DAYS.map((day): [string, string] => [writtenDay(day, form), probedTexts.day(locale, day)]),
  ];
  return pairs
    .filter(([own, probed]) => own !== probed)
    .map(([own, probed]) => `${locale}: ${own} is not ${probed}`);
}

/** A locale is left out where the locale that it falls back to has the same form. */
function withoutRepeats(namesByLocale: Map<string, string>): Map<string, string> {
  const kept = new Map<string, string>();
  const nameOfParent = (locale: string): string | undefined => {
    const cut = locale.lastIndexOf("-");
    return cut < 0 ? undefined : (kept.get(locale.slice(0, cut)) ?? nameOfParent(locale.slice(0, cut)));
  };
  // A shorter tag sorts before the longer ones that start with it.
  for (const [locale, name] of [...namesByLocale].sort(([one], [other]) => (one < other ? -1 : 1))) {
    if (nameOfParent(locale) !== name) {
      kept.set(locale, name);
    }
  }
  return kept;
}

function tableOf(locales: readonly string[]) {
  const forms: Record<string, LocaleForm> = {};
  const namesByForm = new Map<string, string>();
  const namesByLocale = new Map<string, string>();
  const differences: string[] = [];
  for (const locale of locales) {
    const form = probedFormOf(locale);
    const own = differencesOf(locale, form);
    differences.push(...own);
    // A locale whose texts the form cannot write is left out, so a document in it is refused.
    if (own.length > 0) {
      continue;
    }
    const key = JSON.stringify(form);
    // A form is named by the first locale that has it.
    const name = namesByForm.get(key) ?? locale.toLowerCase();
    namesByForm.set(key, name);
    forms[name] = form;
    namesByLocale.set(locale.toLowerCase(), name);
  }
  return { forms, locales: Object.fromEntries(withoutRepeats(namesByLocale)), differences };
}

const candidates = readFileSync(TAGS, "utf8").trim().split("\n");
const supported = candidates.filter((locale) => Intl.NumberFormat.supportedLocalesOf([locale]).length > 0);
const { forms, locales, differences } = tableOf(supported);
const source = `CLDR ${process.versions.cldr}, read through ICU ${process.versions.icu} of Node.js`;
console.log(
  `${supported.length} locales, ${Object.keys(locales).length} kept, ${Object.keys(forms).length} forms`,
);
console.log(`${differences.length} texts differ from the locale data; their locales are left out`);
console.log(differences.slice(0, 60).join("\n"));
if (process.argv.includes("--write")) {
  for (const target of TARGETS) {
    writeFileSync(target, `${JSON.stringify({ source, forms, locales }, null, 2)}\n`);
  }
}
