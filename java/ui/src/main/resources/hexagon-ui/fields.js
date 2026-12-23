// Values, forms and requests. Knows the view of the application, but no page.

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
    "Sign in",
  );

/** A request that was refused. The errors name single properties. */
export class Refused extends Error {
  constructor(message, errors = [], status = 0) {
    super(message);
    this.errors = errors;
    this.status = status;
  }
}

const send = async (method, path, body, tag) => {
  const headers = {
    ...(body !== undefined && { "Content-Type": "application/json" }),
    ...(tag && { "If-Match": tag }),
  };
  let answer;
  try {
    answer = await fetch(`..${path}`, { method, headers, body: body === undefined ? undefined : JSON.stringify(body) });
  } catch {
    throw new Refused("The application cannot be reached");
  }
  if (answer.ok) return answer;
  const problem = await answer.json().catch(() => ({}));
  throw new Refused(problem.detail ?? `The application answered ${answer.status}`, problem.errors, answer.status);
};
/** @param tag the state of the item that the request is meant for, if the application asks for it */
export const call = async (method, path, body, tag) => {
  const answer = await send(method, path, body, tag);
  return answer.status === 204 ? undefined : answer.json();
};
/** An item, and the tag of its state. */
export const tagged = async (path) => {
  const answer = await send("GET", path);
  return [await answer.json(), answer.headers.get("ETag")];
};

/** One part of a list, and whether there is more after it. */
export const listed = async (page, parameters = {}, offset = 0) => {
  const query = new URLSearchParams(parameters);
  if (page.limit) {
    query.set("limit", page.limit);
    query.set("offset", offset);
  }
  const answer = await send("GET", `${page.path}${query.size ? `?${query}` : ""}`);
  const items = await answer.json(),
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
/** A page has no input for a list or an object. */
export const isPlain = ({ schema }) => ["string", "integer", "number", "boolean"].includes(schema.type);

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

/** Turns values into text. Every name is asked for once. */
export const textsOf = (app) => {
  const names = new Map();
  return async (field, value) => {
    if (value === undefined || value === null) return "–";
    if (typeof value === "boolean") return value ? "Yes" : "No";
    if (typeof value === "object") return JSON.stringify(value);
    if (!field.from) return String(value);
    const key = `${field.from}/${value}`;
    if (!names.has(key)) names.set(key, nameOf(app, field, value));
    return String(await names.get(key));
  };
};

const option = (value, text, chosen) =>
  element(
    "option",
    { value: value === undefined ? "" : JSON.stringify(value), selected: value !== undefined && value === chosen },
    text,
  );

/** Chooses an item of another resource. If the list is long, there is a search or a way to load more. */
const chooser = async (app, field, attributes, chosen, open) => {
  const other = app.pages.find((page) => page.path === field.from);
  const select = element("select", attributes),
    empty = () => option(undefined, open ? "All" : "Choose");
  const more = element("button", { type: "button", onclick: () => load(part.end) }, "Show more");
  let part,
    asked = "";
  const load = async (offset) => {
    part = await listed(other, asked ? { q: asked } : {}, offset);
    if (offset === 0) {
      const kept = select.value && JSON.parse(select.value);
      const current = kept || chosen;
      select.replaceChildren(empty());
      if (current && !part.items.some((item) => item.id === current)) {
        select.append(option(current, await nameOf(app, field, current), current));
      }
      chosen = current;
    }
    const known = new Set([...select.options].map((one) => one.value));
    select.append(
      ...part.items
        .filter((item) => !known.has(JSON.stringify(item.id)))
        .map((item) => option(item.id, String(item[field.show] ?? item.id), chosen)),
    );
    more.hidden = !part.more;
  };
  await load(0);
  const find =
    part.more &&
    other.search.some((parameter) => parameter.name === "q") &&
    element("input", {
      type: "search",
      "aria-label": `Search ${field.label}`,
      placeholder: "Search",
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
const controlOf = async (app, field, attributes, value, open) => {
  const { schema } = field;
  // Who may not see the other list types the id instead.
  if (
    field.from &&
    has(
      app.pages.find((page) => page.path === field.from),
      "list",
    )
  )
    return chooser(app, field, attributes, value, open);
  const choices =
    schema.enum?.filter((one) => one !== null).map((one) => [one, String(one)]) ??
    (schema.type === "boolean" && open
      ? [
          [true, "Yes"],
          [false, "No"],
        ]
      : undefined);
  if (choices) {
    const select = element(
      "select",
      attributes,
      option(undefined, open ? "All" : "Choose"),
      choices.map(([one, text]) => option(one, text, value)),
    );
    return [select, select];
  }
  const type = schema.type === "boolean" ? "checkbox" : isNumber(field) ? "number" : (TYPES[schema.format] ?? "text");
  const input = element("input", {
    ...attributes,
    type,
    value: type === "checkbox" ? undefined : value,
    checked: type === "checkbox" && value === true,
    step: schema.type === "integer" ? 1 : type === "number" ? "any" : undefined,
    min: schema.minimum,
    max: schema.maximum,
  });
  return [input, input];
};

const valueOf = (field, control) => {
  if (control.type === "checkbox") return control.checked;
  if (control.validity.badInput) throw new Refused("", [{ property: field.name, message: "is not complete" }]);
  if (control.value === "") return undefined;
  if (control.tagName === "SELECT") return JSON.parse(control.value);
  if (!isNumber(field)) return control.value;
  const number = Number(control.value);
  if (field.schema.type === "integer" && Number.isInteger(number) && !Number.isSafeInteger(number)) {
    throw new Refused("", [{ property: field.name, message: "is too large for this page" }]);
  }
  return number;
};

/** What was refused, and the way on: to the sign-in, or to the latest state of an item that has changed. */
export const complaint = (refused, renew) => [
  refused.message,
  refused.status === 412 && renew && element("button", { type: "button", onclick: renew }, "Load the latest state"),
  refused.status === 401 && signIn(),
];

let count = 0;

/**
 * A form that asks the application and shows what it refuses at the field. The browser checks nothing by
 * itself, so there is one source for every message.
 * @param renew what to do for the latest state of the item
 */
export const formOf = async ({ app, fields, values = {}, verb, submit, renew, search = false, tools = [] }) => {
  const parts = await Promise.all(
    fields.filter(isPlain).map(async (field) => {
      const id = `field-${(count += 1)}`;
      const attributes = {
        id,
        name: field.name,
        "aria-required": !search && field.required ? "true" : undefined,
        "aria-describedby": `${id}-hint ${id}-problem`,
      };
      const [control, shown] = await controlOf(app, field, attributes, values[field.name] ?? undefined, search);
      const problem = element("p", { class: "problem", id: `${id}-problem` });
      const optional =
        !search &&
        !field.required &&
        field.schema.type !== "boolean" &&
        element("span", { class: "optional" }, " (optional)");
      const hint =
        field.schema.description && element("p", { class: "hint", id: `${id}-hint` }, field.schema.description);
      return {
        field,
        control,
        problem,
        shown: element(
          "div",
          { class: "field" },
          element("label", { for: id }, field.label, optional),
          hint,
          shown,
          problem,
        ),
      };
    }),
  );
  const general = element("p", { class: "problem", role: "alert" });
  const show = (refused) => {
    const elsewhere = refused.errors.filter((error) => !parts.some(({ field }) => field.name === error.property));
    parts.forEach(({ field, control, problem }) => {
      const mine = refused.errors.filter((error) => error.property === field.name).map((error) => error.message);
      problem.textContent = mine.join(". ");
      if (mine.length) control.setAttribute("aria-invalid", "true");
      else control.removeAttribute("aria-invalid");
    });
    const message =
      refused.errors.length === 0
        ? complaint(refused, renew)
        : [elsewhere.map((error) => `${error.property}: ${error.message}`).join(". ")];
    general.replaceChildren(...message.filter(Boolean));
    parts.find(({ control }) => control.hasAttribute("aria-invalid"))?.control.focus();
  };
  let busy = false;
  const onsubmit = async (event) => {
    event.preventDefault();
    if (busy) return;
    busy = true;
    try {
      const given = parts.map(({ field, control }) => [field.name, valueOf(field, control)]);
      show(new Refused(""));
      await submit(Object.fromEntries(given.filter(([, value]) => value !== undefined)));
    } catch (error) {
      if (!(error instanceof Refused)) throw error;
      show(error);
    } finally {
      busy = false;
    }
  };
  return element(
    "form",
    { novalidate: true, class: search ? "search" : undefined, role: search ? "search" : undefined, onsubmit },
    parts.map(({ shown }) => shown),
    general,
    element("div", { class: "tools" }, element("button", { class: search ? undefined : "main" }, verb), tools),
  );
};
