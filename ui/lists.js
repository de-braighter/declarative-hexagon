// The table of a list of items, as the list of a page and the start page show it.
import { element, has, isNumber, textsOf } from "./fields.js";
import { wordOf } from "./words.js";

/** The fields that a list shows, in its order; the id has no field of its own. */
const shownOf = (page) => page.list.map((name) => page.fields.find((field) => field.name === name) ?? idOf(name));
const idOf = (name) => ({ name, label: wordOf("Id"), schema: { type: "string" } });

/**
 * The items as a table, the first value of each a link to the item where the person may read it.
 * @param addressOf the address of a page, or of one of its items by id
 * @param choice what the first column holds, if a person can choose items: see choiceOf
 */
export const listTableOf = async ({ app, page, items, addressOf, label = page.title, choice }) => {
  const text = textsOf(app),
    shown = shownOf(page);
  const cell = async (item, field, first) => {
    const content = await text(field, item[field.name]);
    const link = first && has(page, "read") && element("a", { href: addressOf(page, item.id) }, content);
    return element("td", { class: isNumber(field) && "number" }, link || content);
  };
  const rowOf = async (item) => {
    const cells = await Promise.all(shown.map((field, at) => cell(item, field, at === 0)));
    return element("tr", {}, choice?.cellOf(item, cells[0].textContent), cells);
  };
  const rows = await Promise.all(items.map(rowOf));
  const head = shown.map((field) => element("th", { scope: "col", class: isNumber(field) && "number" }, field.label));
  return element(
    "div",
    { class: "scroll", tabindex: 0, role: "region", "aria-label": label },
    element("table", {}, element("thead", {}, element("tr", {}, choice?.head, head)), element("tbody", {}, rows)),
  );
};

/**
 * Lets a person choose items of a list for the actions that one call does with several items. The actions stand
 * below the list, each once the state of every chosen item allows it. Nothing if this page has no such action.
 * @param start does an action with the chosen items, given their names by id
 */
export const choiceOf = (page, items, start) => {
  const actions = page.actions.filter((action) => action.together !== undefined);
  const canChoose = (item) => actions.some((action) => action.from.includes(item[page.state]));
  if (!items.some(canChoose)) return undefined;
  const names = new Map(),
    boxes = new Map(),
    tools = element("div", { class: "tools", "aria-live": "polite" });
  const all = element("input", {
    type: "checkbox",
    "aria-label": wordOf("Select all"),
    onchange: () => {
      for (const box of boxes.values()) box.checked = all.checked;
      follow();
    },
  });
  const follow = () => {
    const chosen = items.filter((item) => boxes.get(item.id)?.checked);
    all.checked = chosen.length === boxes.size;
    all.indeterminate = chosen.length > 0 && !all.checked;
    const allowed = actions.filter((action) => chosen.every((item) => action.from.includes(item[page.state])));
    const given = new Map(chosen.map((item) => [item.id, names.get(item.id)]));
    tools.replaceChildren(...(chosen.length === 0 ? [] : allowed.map((action) => buttonOf(action, given, start))));
  };
  return {
    head: element("th", { scope: "col", class: "choice-of-items" }, all),
    cellOf: (item, name) => {
      const box =
        canChoose(item) &&
        element("input", { type: "checkbox", "aria-label": wordOf("Select {item}", { item: name }), onchange: follow });
      names.set(item.id, name);
      if (box) boxes.set(item.id, box);
      return element("td", { class: "choice-of-items" }, box);
    },
    tools,
  };
};

/** One call takes only so many items, so a button for more cannot be pressed and says why. */
const buttonOf = (action, given, start) => {
  const isTooMany = given.size > action.together;
  return element(
    "button",
    { class: "main", disabled: isTooMany, onclick: () => start(action, given) },
    `${action.label} (${isTooMany ? `${given.size} > ${action.together}` : given.size})`,
  );
};
