// Lists every locale that the locale data of the Node.js that runs this file holds. No runtime
// names them, so each tag that a language, a script and a region can form is asked for.
const LETTERS = [..."abcdefghijklmnopqrstuvwxyz"];
const NUMERIC_REGIONS = 1000;
const NUMERIC_DIGITS = 3;

const wordsOf = (length: number): string[] =>
  length === 0 ? [""] : wordsOf(length - 1).flatMap((word) => LETTERS.map((letter) => word + letter));
const resolved = (tag: string): string => new Intl.NumberFormat(tag).resolvedOptions().locale;
/** The data holds a tag where it does not answer it by a shorter one. */
const isHeld = (tag: string): boolean => resolved(tag) === Intl.getCanonicalLocales(tag)[0];

/** Also a code that the data only knows as another name of a language, such as `iw` of `he`. */
const languages = (): string[] =>
  [...wordsOf(2), ...wordsOf(3)].filter((code) => Intl.NumberFormat.supportedLocalesOf(code).length > 0);

function scripts(): string[] {
  const names = new Intl.DisplayNames("en", { type: "script", fallback: "none" });
  const titled = (word: string): string => word.charAt(0).toUpperCase() + word.slice(1);
  return wordsOf(4)
    .map(titled)
    .filter((script) => names.of(script) !== undefined);
}

const regions = (): string[] => [
  ...wordsOf(2).map((word) => word.toUpperCase()),
  ...Array.from({ length: NUMERIC_REGIONS }, (_, region) => String(region).padStart(NUMERIC_DIGITS, "0")),
];

const heldWith = (stem: string, parts: readonly string[]): string[] =>
  parts.map((part) => `${stem}-${part}`).filter(isHeld);

/** A language, with each script and each region that the data holds for it, sorted. */
export function candidateLocales(): string[] {
  const allScripts = scripts();
  const allRegions = regions();
  const ofLanguage = (language: string): string[] => {
    const written = heldWith(language, allScripts);
    const stems = [language, ...written];
    return [...stems, ...stems.flatMap((stem) => heldWith(stem, allRegions))];
  };
  return languages().flatMap(ofLanguage).sort();
}
