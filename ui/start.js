// The start page, the lists below an item and the pages of text that ui.yaml names. The view in app.json says what they show.
import { Refused, complaint, element, has, listed } from "./fields.js";
import { filesOf } from "./files.js";
import { listTableOf } from "./lists.js";
import { wordOf } from "./words.js";

/** The heading of a page and its tools. */
const topOf = (text) => element("div", { class: "top" }, element("h1", { tabindex: -1 }, text));

/**
 * One count or one list of another page, narrowed by values of its search, with the way to the whole list.
 * @param shownPages the pages that this person may see
 */
const shownOf = async ({ app, entry, shownPages, addressOf }) => {
  const page = shownPages.find((one) => one.path === (entry.count ?? entry.list) && has(one, "list"));
  if (page === undefined) return undefined;
  const label = entry.label ?? page.title;
  const all = element("a", { href: `${addressOf(page)}?${new URLSearchParams(entry.where)}` }, wordOf("Show all"));
  const heading = element("h2", {}, label);
  try {
    if (page.files && entry.by !== undefined) return await filesOf({ page, entry, all, label });
    const part = await listed(page, entry.where);
    if (entry.count !== undefined) {
      const number = element("p", { class: "total" }, String(part.total));
      return element("section", { class: "count" }, heading, number, all);
    }
    const content =
      part.items.length === 0
        ? element("p", {}, wordOf("Nothing here yet."))
        : await listTableOf({ app, page, items: part.items, addressOf, label });
    return element("section", { class: "listed" }, heading, content, all);
  } catch (error) {
    if (!(error instanceof Refused)) throw error;
    return element("section", {}, heading, element("p", { class: "problem", role: "alert" }, complaint(error)));
  }
};

/** The lists that an item shows below itself, such as its history or its files, as far as this person may see them. */
export const listsBelow = async ({ app, page, id, shownPages, addressOf }) => {
  const entries = (page.lists ?? []).map((entry) => ({ ...entry, where: { ...entry.where, [entry.by]: id } }));
  const shown = await Promise.all(entries.map((entry) => shownOf({ app, entry, shownPages, addressOf })));
  const lists = shown.filter(Boolean);
  return lists.length === 0 ? [] : [element("div", { class: "below" }, lists)];
};

/** The start page: what the application names, as far as this person may see it. */
export const drawStart = async ({ app, shownPages, addressOf }) => {
  const shown = await Promise.all(app.start.show.map((entry) => shownOf({ app, entry, shownPages, addressOf })));
  return [topOf(app.start.title), element("div", { class: "start" }, shown.filter(Boolean))];
};

/** The blocks of a text: headings with #, points with -, and paragraphs, which a blank line ends. */
export const blocksOf = (text) => {
  const blocks = [],
    paragraph = [],
    points = [];
  // The parts are emptied in place, since each line adds to the same ones.
  const end = () => {
    if (paragraph.length > 0) blocks.push(element("p", {}, paragraph.splice(0).join(" ")));
    if (points.length > 0) blocks.push(element("ul", {}, points.splice(0).map((point) => element("li", {}, point))));
  };
  const lines = text.split(/\r\n|\n|\r/).map((one) => one.trim());
  for (const line of lines) blocks.push(...blockOf(line, end, paragraph, points));
  end();
  return blocks;
};

const HEADING = /^(#{1,3})\s+(.*)$/;
const POINT = /^[-*]\s+(.*)$/;

/** What one line adds: a heading at once, or a part of a paragraph or of points, which the next block ends. */
const blockOf = (line, end, paragraph, points) => {
  const heading = HEADING.exec(line),
    point = POINT.exec(line);
  if (heading) {
    end();
    return [element(`h${heading[1].length + 1}`, {}, heading[2])];
  }
  if (point) {
    if (paragraph.length > 0) end();
    points.push(point[1]);
  } else if (line === "") end();
  else {
    if (points.length > 0) end();
    paragraph.push(line);
  }
  return [];
};

/** A page of text. */
export const drawText = (text) => [topOf(text.title), element("div", { class: "text" }, blocksOf(text.text))];
