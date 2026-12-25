// The table of a list of items, as the list of a page and the start page show it.
import { element, has, isNumber, textsOf } from "./fields.js";
import { wordOf } from "./words.js";

/** The fields that a list shows, in its order; the id has no field of its own. */
const shownOf = (page) => page.list.map((name) => page.fields.find((field) => field.name === name) ?? idOf(name));
const idOf = (name) => ({ name, label: wordOf("Id"), schema: { type: "string" } });

/**
 * The items as a table, the first value of each a link to the item where the person may read it.
 * @param addressOf the address of a page, or of one of its items by id
 */
export const listTableOf = async ({ app, page, items, addressOf, label = page.title }) => {
  const text = textsOf(app),
    shown = shownOf(page);
  const cell = async (item, field, first) => {
    const content = await text(field, item[field.name]);
    const link = first && has(page, "read") && element("a", { href: addressOf(page, item.id) }, content);
    return element("td", { class: isNumber(field) && "number" }, link || content);
  };
  const rowOf = async (item) =>
    element("tr", {}, await Promise.all(shown.map((field, at) => cell(item, field, at === 0))));
  const rows = await Promise.all(items.map(rowOf));
  const head = shown.map((field) => element("th", { scope: "col", class: isNumber(field) && "number" }, field.label));
  return element(
    "div",
    { class: "scroll", tabindex: 0, role: "region", "aria-label": label },
    element("table", {}, element("thead", {}, element("tr", {}, head)), element("tbody", {}, rows)),
  );
};
