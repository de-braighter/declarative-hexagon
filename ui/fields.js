// Values, forms and requests. Knows the view of the application, but no page.
import { followWhen, groupsOf, tonedOf, wordsOfValue } from "./layout.js";
import { inSentenceOf, numberOf, timeOf, wordOf } from "./words.js";

/** Text goes into the page as text only, so nothing that somebody has typed can become markup. */
export const element = (tag, attributes = {}, ...children) => {
  const made = document.createElement(tag);
  for (const [name, value] of Object.entries(attributes)) {
    if (name.startsWith("on")) made.addEventListener(name.slice(2), value);
    else if (value === true) made.setAttribute(name, "");
    else if (value !== false && value !== undefined && value !== null) made.setAttribute(name, value);
  }
  made.append(...children.flat().filter((child) => child !== undefined && child !== null && child !== false));
  return made;
};

/** Who uses this page, and what this person may do. The application checks it again with every request. */
export const who = await (await fetch("person.json")).json();
/** Leads to the sign-in and back to where the person is now. */
export const signIn = () =>
  who.signIn &&
  element(
    "a",
    { class: "button", href: `../sign-in?back=${encodeURIComponent(location.pathname + location.hash)}` },
    wordOf("Sign in"),
  );

/** A request that was refused. The errors name single properties. */
export class Refused extends Error {
  constructor(message, errors = [], status = 0) {
    super(message);
    this.errors = errors;
    this.status = status;
  }
}

/** Whether a number of the browser stands for exactly what the text says. It keeps 15 digits for sure. */
const isExact = (number, text) => {
  const digits = text
    .replace(/e.*/i, "")
    .replace(/\D/g, "")
    .replace(/^0+|0+$/g, "");
  if (number === 0) return digits === "";
  return digits.length <= 15 && Number.isFinite(number) && Math.abs(number) > 1e-290;
};
/** Whether this browser can send a number again that it cannot calculate with. */
const keepsNumbers = typeof JSON.rawJSON === "function";
/** What a text of JSON says. A number that the browser would round stays the text that it was. */
const contentOf = (text) =>
  JSON.parse(text, (_, value, context) =>
    keepsNumbers && typeof value === "number" && !isExact(value, context.source) ? JSON.rawJSON(context.source) : value,
  );
/** Whether nothing of the text is lost when this browser sends it again. */
const canKeep = (text) =>
  keepsNumbers ||
  (text.replace(/"(\\.|[^"\\])*"/g, "").match(/\d[\d.eE+-]*/g) ?? []).every((one) => isExact(Number(one), one));
/** A value as text, also a number that is kept as it was. */
const written = (value) => (typeof value === "object" ? JSON.stringify(value) : String(value));

/** @param type what the answer shall be, where it is not the JSON of an item */
const send = async (method, path, body, tag, type) => {
  const headers = {
    ...(type !== undefined && { Accept: type }),
    ...(body !== undefined && { "Content-Type": "application/json" }),
    ...(tag && { "If-Match": tag }),
  };
  let answer;
  try {
    answer = await fetch(`..${path}`, { method, headers, body: body === undefined ? undefined : JSON.stringify(body) });
  } catch {
    throw new Refused(wordOf("The application cannot be reached"));
  }
  if (answer.ok) return answer;
  const problem = await answer.json().catch(() => ({}));
  const said = problem.detail ?? wordOf("The application answered {status}", { status: answer.status });
  throw new Refused(said, problem.errors, answer.status);
};
/** @param tag the state of the item that the request is meant for, if the application asks for it */
export const call = async (method, path, body, tag) => {
  const answer = await send(method, path, body, tag);
  return answer.status === 204 ? undefined : contentOf(await answer.text());
};
/** An item, the tag of its state, and whether this browser can send it back as it was. */
export const tagged = async (path) => {
  const answer = await send("GET", path);
  const text = await answer.text();
  return [contentOf(text), answer.headers.get("ETag"), canKeep(text)];
};

/** What a file holds, in the type that it has. */
export const contentAt = async (path, type) => (await send("GET", path, undefined, undefined, type)).blob();

/** One part of a list, and whether there is more after it. */
export const listed = async (page, parameters = {}, offset = 0) => {
  const query = new URLSearchParams(parameters);
  if (page.limit) {
    query.set("limit", page.limit);
    query.set("offset", offset);
  }
  const answer = await send("GET", `${page.path}${query.size ? `?${query}` : ""}`);
  const items = contentOf(await answer.text()),
    counted = answer.headers.get("X-Total-Count");
  const total = counted === null ? undefined : Number(counted),
    end = offset + items.length;
  return {
    items,
    total,
    offset,
    end,
    more: !page.limit ? false : total === undefined ? items.length === page.limit : end < total,
  };
};

export const has = (page, operation) => page.operations.includes(operation);
export const isNumber = ({ schema }) => schema.type === "integer" || schema.type === "number";
const isPlain = ({ schema }) => ["string", "integer", "number", "boolean"].includes(schema.type);
/** A list has fields if its entries are made of single values. There is no input for any other list or an object. */
export const canEnter = (field) => isPlain(field) || Boolean(field.fields);

/** The text that stands for the item with this id. The id itself, if the item is gone. */
const nameOf = async (app, field, id) => {
  const other = app.pages.find((page) => page.path === field.from);
  try {
    if (has(other, "read")) return (await call("GET", `${other.path}/${encodeURIComponent(id)}`))[field.show] ?? id;
    if (!has(other, "list")) return id;
    for (let part = await listed(other); ; part = await listed(other, {}, part.end)) {
      const found = part.items.find((item) => item.id === id);
      if (found || !part.more) return found?.[field.show] ?? id;
    }
  } catch {
    return id;
  }
};

const isListOfTexts = (value) =>
  Array.isArray(value) && value.length > 0 && value.every((one) => typeof one === "string");

/** Turns values into text. Every name is asked for once. */
export const textsOf = (app) => {
  const names = new Map();
  return async (field, value) => {
    if (value === undefined || value === null) return "–";
    if (typeof value === "boolean") return value ? wordOf("Yes") : wordOf("No");
    if (field.fields && Array.isArray(value)) return String(value.length);
    if (field.decimals !== undefined && isNumber(field)) return numberOf(written(value), field.decimals);
    if (field.tones || field.values) return tonedOf(field, value, field.values ? wordsOfValue(field, value) : written(value));
    if (field.schema.format === "date-time" && typeof value === "string") return timeOf(value);
    if (isListOfTexts(value)) return value.join(", ");
    if (!field.from || typeof value === "object") return written(value);
    const key = `${field.from}/${value}`;
    if (!names.has(key)) names.set(key, nameOf(app, field, value));
    return written(await names.get(key));
  };
};

const option = (value, text, chosen) =>
  element(
    "option",
    { value: value === undefined ? "" : JSON.stringify(value), selected: value !== undefined && value === chosen },
    text,
  );

/**
 * Chooses an item of another resource. If the list is long, there is a search or a way to load more.
 * @param within the id of the words that tell the same fields of several entries apart
 */
const chooser = async (app, field, attributes, chosen, open, within) => {
  const other = app.pages.find((page) => page.path === field.from);
  const select = element("select", attributes),
    empty = () => option(undefined, open ? wordOf("All") : wordOf("Choose"));
  /** The name of a part that is there once in every entry begins with the words of the entry. */
  const partNamed = (name) => ({
    id: `${attributes.id}-${name}`,
    "aria-labelledby": within && `${within} ${attributes.id}-${name}`,
  });
  const more = element(
    "button",
    { type: "button", ...partNamed("more"), onclick: () => load(part.end) },
    wordOf("Show more"),
  );
  let part,
    asked = "";
  const load = async (offset) => {
    const mine = asked,
      found = await listed(other, mine ? { q: mine } : {}, offset);
    if (mine !== asked) return; // the person has typed on in the meantime
    part = found;
    if (offset === 0) {
      // What is chosen stays chosen, also if the search does not find it. Nothing may wait from here on.
      const [current] = select.selectedOptions;
      select.replaceChildren(empty(), ...(current?.value ? [current] : []));
      if (current?.value) current.selected = true;
    }
    const known = new Set([...select.options].map((one) => one.value));
    select.append(
      ...part.items
        .filter((item) => !known.has(JSON.stringify(item.id)))
        .map((item) => option(item.id, written(item[field.show] ?? item.id))),
    );
    more.hidden = !part.more;
  };
  if (chosen) select.append(option(chosen, written(await nameOf(app, field, chosen)), chosen));
  await load(0);
  const find =
    part.more &&
    other.search.some((parameter) => parameter.name === "q") &&
    element("input", {
      type: "search",
      ...partNamed("search"),
      "aria-label": wordOf("Search {field}", { field: field.label }),
      placeholder: wordOf("Search"),
      oninput: (event) => {
        asked = event.target.value.trim();
        clearTimeout(find.timer);
        find.timer = setTimeout(() => load(0), 200);
      },
    });
  return [select, element("div", { class: "choice" }, find, select, more)];
};

const TYPES = { date: "date", email: "email" };

/** @param open whether nothing chosen is an answer too, as in a search */
const controlOf = async (app, field, attributes, value, open, within) => {
  const { schema } = field;
  // Who may not see the other list types the id instead.
  if (
    field.from &&
    has(
      app.pages.find((page) => page.path === field.from),
      "list",
    )
  )
    return chooser(app, field, attributes, value, open, within);
  const choices =
    schema.enum?.filter((one) => one !== null).map((one) => [one, wordsOfValue(field, one)]) ??
    (schema.type === "boolean" && open
      ? [
          [true, wordOf("Yes")],
          [false, wordOf("No")],
        ]
      : undefined);
  if (choices) {
    const select = element(
      "select",
      attributes,
      option(undefined, open ? wordOf("All") : wordOf("Choose")),
      choices.map(([one, text]) => option(one, text, value)),
    );
    return [select, select];
  }
  if (schema.type === "string" && /[\r\n]/.test(value)) {
    const lines = element("textarea", { ...attributes, rows: 3 });
    lines.value = value;
    return [lines, lines];
  }
  const type = schema.type === "boolean" ? "checkbox" : isNumber(field) ? "number" : (TYPES[schema.format] ?? "text");
  const input = element("input", {
    ...attributes,
    type,
    value: type === "checkbox" || value === undefined ? undefined : written(value),
    checked: type === "checkbox" && value === true,
    step: schema.type === "integer" ? 1 : type === "number" ? "any" : undefined,
    min: schema.minimum,
    max: schema.maximum,
  });
  return [input, input];
};

const valueOf = (field, control) => {
  if (control.type === "checkbox") return control.checked;
  if (control.validity.badInput) throw new Refused("", [{ property: field.name, message: wordOf("is not complete") }]);
  if (control.value === "") return undefined;
  if (control.tagName === "SELECT") return JSON.parse(control.value);
  if (!isNumber(field)) return control.value;
  const number = Number(control.value);
  if (isExact(number, control.value)) return number;
  if (keepsNumbers) return JSON.rawJSON(control.value.replace(/^(-?)0+(?=\d)/, "$1").replace(/^(-?)(?=\.)/, "$10"));
  throw new Refused("", [{ property: field.name, message: wordOf("is too long for this browser") }]);
};

/** What was refused, and the way on: to the sign-in, or to the latest state of an item that has changed. */
export const complaint = (refused, renew) => [
  refused.message,
  refused.status === 412 &&
    renew &&
    element("button", { type: "button", onclick: renew }, wordOf("Load the latest state")),
  refused.status === 401 && signIn(),
];

let count = 0;

/** The messages of a refusal, and whether there are any. */
const tell = (problem, errors) => {
  problem.textContent = errors.map((error) => error.message).join(". ");
  return errors.length > 0;
};

/**
 * One value in a form.
 * @param isKept whether the value comes from the application, so it goes back as it was if nobody changes it
 * @param within the id of the words that a field belongs to, because every entry of a list has the same fields
 */
const partOf = async (app, field, value, { search, isKept, within }) => {
  const id = `field-${(count += 1)}`;
  const attributes = {
    id,
    name: field.name,
    "aria-required": !search && field.required ? "true" : undefined,
    "aria-labelledby": within && `${within} ${id}-label`,
    "aria-describedby": `${id}-hint ${id}-problem`,
  };
  const [control, shown] = await controlOf(app, field, attributes, value ?? undefined, search, within);
  // What is not there and has to be there is not as good as it was.
  let isUntouched = isKept && !(value === undefined && field.required);
  control.addEventListener("input", () => {
    isUntouched = false;
  });
  const problem = element("p", { class: "problem", id: `${id}-problem` });
  const optional =
    !search &&
    !field.required &&
    field.schema.type !== "boolean" &&
    element("span", { class: "optional" }, ` (${wordOf("optional")})`);
  const hint = field.schema.description && element("p", { class: "hint", id: `${id}-hint` }, field.schema.description);
  return {
    field,
    value: () => (isUntouched ? value : valueOf(field, control)),
    show: (errors) => {
      if (tell(problem, errors)) control.setAttribute("aria-invalid", "true");
      else control.removeAttribute("aria-invalid");
    },
    shown: element(
      "div",
      { class: "field" },
      element("label", { for: id, id: `${id}-label` }, field.label, optional),
      hint,
      shown,
      problem,
    ),
  };
};

/** The way to a place inside a list, such as ["1", "quantity"] for /lines/1/quantity. */
const wayTo = ({ at }) =>
  (at ?? "")
    .split("/")
    .slice(2)
    .map((name) => name.replaceAll("~1", "/").replaceAll("~0", "~"));

/** A list in a form: a group of fields for each entry, with buttons to add and to remove one. */
const listOf = async (app, field, given) => {
  const id = `field-${(count += 1)}`,
    name = inSentenceOf(field.entry);
  const rows = [],
    coming = new Set(),
    entries = element("div", { class: "entries" });
  const problem = element("p", { class: "problem", id: `${id}-problem` });
  const add = element("button", { type: "button", onclick: () => more() }, wordOf("Add {entry}", { entry: name }));
  const number = () =>
    rows.forEach((row, at) => {
      row.words.textContent = wordOf("{entry} {number}", { entry: field.entry, number: at + 1 });
      row.remove.textContent = wordOf("Remove {entry} {number}", { entry: name, number: at + 1 });
    });
  /** @param isKept whether the entry comes from the application. What it holds beside its fields then stays with it. */
  const rowOf = async (entry, isKept) => {
    const words = element("legend", { id: `field-${(count += 1)}` });
    const parts = await Promise.all(field.fields.map((one) => partOf(app, one, entry[one.name], { isKept, within: words.id })));
    const row = { entry, words, parts };
    row.remove = element("button", { type: "button", onclick: () => less(row) });
    row.shown = element(
      "fieldset",
      { class: "entry" },
      words,
      parts.map(({ shown }) => shown),
      row.remove,
    );
    return row;
  };
  const place = (row) => {
    rows.push(row);
    entries.append(row.shown);
    number();
  };
  const more = async () => {
    const made = rowOf({}, false);
    problem.textContent = "";
    coming.add(made);
    try {
      const row = await made;
      place(row);
      row.shown.querySelector("input, select").focus();
    } catch (error) {
      if (!(error instanceof Refused)) throw error;
      problem.replaceChildren(...complaint(error).filter(Boolean));
    } finally {
      coming.delete(made);
    }
  };
  const less = (row) => {
    const at = rows.indexOf(row);
    rows.splice(at, 1);
    row.shown.remove();
    number();
    (rows[at] ?? rows[at - 1])?.remove.focus();
    if (rows.length === 0) add.focus();
  };
  // A list that has to be there begins with a first entry to fill in.
  const first = given?.map((entry) => rowOf(entry, true)) ?? (field.required ? [rowOf({}, false)] : []);
  for (const row of await Promise.all(first)) place(row);
  const entered = (row, at) => {
    const known = new Set(field.fields.map((one) => one.name));
    const values = row.parts.map((part) => {
      try {
        return [part.field.name, part.value()];
      } catch (error) {
        const place = `/${field.name}/${at}/${part.field.name}`;
        throw new Refused(
          "",
          error.errors.map(({ message }) => ({ property: field.name, message, at: place })),
        );
      }
    });
    // The contract refuses what a closed entry does not know, even if it has known it before.
    const goes = ([name, value]) => value !== undefined && (known.has(name) || !field.closed);
    return Object.fromEntries(Object.entries({ ...row.entry, ...Object.fromEntries(values) }).filter(goes));
  };
  const optional = !field.required && element("span", { class: "optional" }, ` (${wordOf("optional")})`);
  const hint = field.schema.description && element("p", { class: "hint", id: `${id}-hint` }, field.schema.description);
  const shown = element(
    "fieldset",
    { class: "list", "aria-describedby": `${id}-hint ${id}-problem`, tabindex: -1 },
    element("legend", {}, field.label, optional),
    hint,
    entries,
    problem,
    add,
  );
  return {
    field,
    shown,
    // An entry that is still on its way was wanted too.
    ready: () => Promise.all(coming),
    // None is something else than an empty list, and the only answer if the contract refuses an empty one.
    value: () =>
      rows.length === 0 && !field.required && (!given || field.schema.minItems > 0) ? undefined : rows.map(entered),
    show: (errors) => {
      const left = new Set(errors);
      rows.forEach((row, at) =>
        row.parts.forEach((part) => {
          const mine = errors.filter((error) => {
            const [entry, one] = wayTo(error);
            return entry === String(at) && one === part.field.name;
          });
          mine.forEach((error) => left.delete(error));
          part.show(mine);
        }),
      );
      const others = [...left].map((error) => {
        const [entry] = wayTo(error);
        if (entry === undefined) return error;
        const where = wordOf("{entry} {number}", { entry: field.entry, number: Number(entry) + 1 });
        return { message: `${where} ${error.message}` };
      });
      if (tell(problem, others)) shown.setAttribute("aria-invalid", "true");
      else shown.removeAttribute("aria-invalid");
    },
  };
};

/** A list to read: a table with a row for each entry. */
export const tableOf = async (field, value, text) =>
  element(
    "div",
    { class: "scroll", tabindex: 0, role: "region", "aria-label": field.label },
    element(
      "table",
      {},
      element(
        "thead",
        {},
        element(
          "tr",
          {},
          field.fields.map((one) => element("th", { scope: "col", class: isNumber(one) && "number" }, one.label)),
        ),
      ),
      element(
        "tbody",
        {},
        await Promise.all(
          value.map(async (entry) =>
            element(
              "tr",
              {},
              await Promise.all(
                field.fields.map(async (one) =>
                  element("td", { class: isNumber(one) && "number" }, await text(one, entry[one.name])),
                ),
              ),
            ),
          ),
        ),
      ),
    ),
  );

/**
 * A form that asks the application and shows what it refuses at the field. The browser checks nothing by
 * itself, so there is one source for every message.
 * @param values what the fields begin with, if there is an item or a search already
 * @param renew what to do for the latest state of the item
 */
export const formOf = async ({ app, fields, values, verb, submit, renew, search = false, tools = [], sections, beside = [] }) => {
  const parts = await Promise.all(
    fields
      .filter(canEnter)
      .map((field) =>
        field.fields
          ? listOf(app, field, values?.[field.name])
          : partOf(app, field, values?.[field.name], { search, isKept: Boolean(values) && !search }),
      ),
  );
  const general = element("p", { class: "problem", role: "alert" });
  const show = (refused) => {
    const elsewhere = refused.errors.filter((error) => !parts.some(({ field }) => field.name === error.property));
    parts.forEach((part) => part.show(refused.errors.filter((error) => error.property === part.field.name)));
    const message =
      refused.errors.length === 0
        ? complaint(refused, renew)
        : [elsewhere.map((error) => `${error.property}: ${error.message}`).join(". ")];
    general.replaceChildren(...message.filter(Boolean));
    form.querySelector("[aria-invalid]")?.focus();
  };
  let busy = false;
  const onsubmit = async (event) => {
    event.preventDefault();
    if (busy) return;
    busy = true;
    try {
      await Promise.all(parts.map(({ ready }) => ready?.()));
      const given = parts.map(({ field, value }) => [field.name, value()]);
      show(new Refused(""));
      await submit(Object.fromEntries(given.filter(([, value]) => value !== undefined)));
    } catch (error) {
      if (!(error instanceof Refused)) throw error;
      show(error);
    } finally {
      busy = false;
    }
  };
  const form = element(
    "form",
    { novalidate: true, class: search ? "search" : undefined, role: search ? "search" : undefined, onsubmit },
    arranged([...parts, ...beside], sections),
    general,
    element("div", { class: "tools" }, element("button", { class: search ? undefined : "main" }, verb), tools),
  );
  followWhen(form, parts, (name) => values?.[name]);
  return form;
};

/** The parts of a form, and what stands beside them, in the groups of the sections, each named group a fieldset. */
const arranged = (parts, sections) => {
  if (!sections) return parts.map(({ shown }) => shown);
  const partOfField = new Map(parts.map((part) => [part.field, part]));
  return groupsOf(sections, parts.map(({ field }) => field)).flatMap(({ title, fields }) => {
    const shown = fields.map((field) => partOfField.get(field).shown);
    return title === undefined
      ? shown
      : element("fieldset", { class: "section" }, element("legend", {}, title), shown);
  });
};
