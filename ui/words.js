// The page's own words, in the words that the application's ui.yaml gives them. Without one, the English words.

/** Every word of the page, by its English words; {name} stands for a value that the page puts in. */
let given = {};
/** Whether the page speaks English, which writes a name inside a sentence in small letters. */
let isEnglish = true;

/** Takes the words and the language of the view, once it is there. */
export const takeWords = (words, language) => {
  given = words ?? {};
  isEnglish = language === undefined || language === "en" || language.startsWith("en-");
};

/** The words for a key, with each {name} replaced by its value. */
export const wordOf = (key, values = {}) =>
  (given[key] ?? key).replace(/\{([a-z]+)\}/g, (whole, name) => (name in values ? String(values[name]) : whole));

/** A name as it stands inside a sentence: in small letters in English, as it is in other languages. */
export const inSentenceOf = (name) => (isEnglish ? name.toLowerCase() : name);
