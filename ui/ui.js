// Draws the pages: a list, a new item, and one item with its actions. The view in app.json says what there is.
import {
  Refused,
  call,
  canEnter,
  complaint,
  element,
  formOf,
  has,
  listed,
  signIn,
  tableOf,
  tagged,
  textsOf,
  who,
} from "./fields.js";
import { groupsOf, hideUnseen, isShown } from "./layout.js";
import { choiceOf, listTableOf } from "./lists.js";
import { partsOf, takeOwn } from "./own.js";
import { drawStart, drawText, listsBelow } from "./start.js";
import { inSentenceOf, takeWords, wordOf } from "./words.js";

const app = await (await fetch("app.json")).json();
takeWords(app.words, app.language);
if (app.language) document.documentElement.lang = app.language;
// What this person may not do is not offered.
for (const page of app.pages) {
  const may = who.may?.[page.path] ?? { operations: [], actions: [] };
  page.operations = page.operations.filter((operation) => may.operations.includes(operation));
  page.actions = page.actions
    .filter(({ name }) => may.actions.includes(name) || may.together?.includes(name))
    .map(({ together, ...action }) => ({
      ...action,
      ...(may.together?.includes(action.name) && { together }),
      onItem: may.actions.includes(action.name),
    }));
  hideUnseen(page, may.unseen ?? []);
  // A file is added below its item, where there is a way to choose one. Its content is no text to read.
  if (page.files) {
    page.canAdd = has(page, "create");
    page.operations = page.operations.filter((operation) => operation !== "create");
    hideUnseen(page, [page.files.content]);
  }
}
const shownPages = app.pages.filter((page) => ["list", "create", "read"].some((operation) => has(page, operation)));
const inMenu = shownPages.filter((page) => page.menu !== false);
const onlyCreates = (page) => has(page, "create") && !has(page, "list") && !has(page, "read");
const [title, menu, person, main, notice] = ["title", "pages", "person", "page", "notice"].map((id) =>
  document.getElementById(id),
);
/** No id looks like this in an address, because a plus sign in an id is written as %2B. */
const NEW = "+";
const addressOf = (page, id) =>
  `#${page.path}${id === undefined ? "" : `/${id === NEW ? NEW : encodeURIComponent(id)}`}`;

const say = (text) => {
  notice.textContent = text;
  clearTimeout(say.timer);
  say.timer = setTimeout(() => {
    notice.textContent = "";
  }, 5000);
};
const top = (text, ...tools) => element("div", { class: "top" }, element("h1", { tabindex: -1 }, text), ...tools);
const go = (address) => {
  if (location.hash === address) draw();
  else location.hash = address;
};

const drawList = async (page, query) => {
  const asked = Object.fromEntries(new URLSearchParams(query)),
    offset = Number(asked.offset ?? 0);
  delete asked.offset;
  const find = (values) => go(`${addressOf(page)}?${new URLSearchParams(values)}`);
  // An address knows only text, a field needs the value.
  const values = Object.fromEntries(
    page.search
      .filter(({ name }) => name in asked)
      .map((field) => [field.name, field.schema.type === "string" ? asked[field.name] : JSON.parse(asked[field.name])]),
  );
  const search =
    page.search.length > 0 &&
    (await formOf({ app, fields: page.search, values, verb: wordOf("Search"), submit: find, search: true }));
  const tools =
    has(page, "create") && element("a", { class: "button main", href: addressOf(page, NEW) }, wordOf("New"));
  let part;
  try {
    part = await listed(page, asked, offset);
  } catch (error) {
    if (!(error instanceof Refused)) throw error;
    return [top(page.title, tools), search, element("p", { class: "problem", role: "alert" }, complaint(error))];
  }
  const turn = (label, to) =>
    element(
      "a",
      { class: "button", href: `${addressOf(page)}?${new URLSearchParams({ ...asked, offset: to })}` },
      label,
    );
  const problem = element("p", { class: "problem", role: "alert" });
  const choice = choiceOf(page, part.items, (action, names) => startTogether(page, action, names, problem));
  const words = { from: offset + 1, to: part.end, total: part.total };
  const range =
    part.items.length > 0 &&
    (part.total === undefined ? wordOf("{from} to {to}", words) : wordOf("{from} to {to} of {total}", words));
  return [
    top(page.title, tools),
    search,
    part.items.length === 0
      ? element("p", {}, query ? wordOf("Nothing found.") : wordOf("Nothing here yet."))
      : await listTableOf({ app, page, items: part.items, addressOf, choice }),
    problem,
    choice?.tools,
    page.limit &&
      (offset > 0 || part.more) &&
      element(
        "div",
        { class: "tools" },
        offset > 0 && turn(wordOf("Previous"), Math.max(0, offset - page.limit)),
        element("span", {}, range),
        part.more && turn(wordOf("Next"), part.end),
      ),
  ];
};

/** For a resource without a list: whoever knows the id can open the item. */
const drawEntrance = async (page) => [
  top(
    page.title,
    has(page, "create") && element("a", { class: "button main", href: addressOf(page, NEW) }, wordOf("New")),
  ),
  has(page, "read") &&
    (await formOf({
      app,
      fields: [{ name: "id", label: wordOf("Id"), required: true, schema: { type: "string" } }],
      verb: wordOf("Open"),
      submit: async ({ id }) => {
        if (id === undefined) throw new Refused("", [{ property: "id", message: wordOf("is required") }]);
        go(addressOf(page, id));
      },
    })),
];

const factsOf = (facts) =>
  element("dl", {}, facts.map(([label, value]) => [element("dt", {}, label), element("dd", {}, value)]).flat());

/** The item as anybody reads it later, or nothing where this person cannot read it. */
const readAgain = async (page, id) => {
  if (!has(page, "read")) return {};
  try {
    return await call("GET", `${page.path}/${encodeURIComponent(id)}`);
  } catch (error) {
    if (!(error instanceof Refused)) throw error;
    return {};
  }
};

/** What the application has said about a new item and does not say again, such as a code that it tells once. */
const drawMade = async (page, made, fields) => {
  const text = textsOf(app);
  const next = has(page, "read")
    ? element("a", { class: "button main", href: addressOf(page, made.id) }, wordOf("Open"))
    : element("a", { class: "button", href: addressOf(page) }, wordOf("Back"));
  return [
    top(page.item),
    element("p", {}, wordOf("This may not be shown again. Keep what you need.")),
    factsOf(await Promise.all(fields.map(async (field) => [field.label, await text(field, made[field.name])]))),
    element("div", { class: "tools" }, next),
  ];
};

const showSaved = async (page, made) => {
  const answered = page.fields.filter((field) => field.readOnly && made[field.name] != null);
  const again = answered.length > 0 ? await readAgain(page, made.id) : {};
  const once = answered.filter((field) => again[field.name] == null);
  say(wordOf("Saved"));
  if (once.length === 0) return go(addressOf(page, has(page, "read") ? made.id : undefined));
  // The answer has no address of its own, so the way on from here is always another one.
  history.replaceState(null, "", addressOf(page, NEW));
  show(await drawMade(page, made, once));
};

const drawNew = async (page) => [
  top(wordOf("New: {item}", { item: page.item })),
  await formOf({
    app,
    fields: page.fields.filter((field) => !field.readOnly),
    sections: page.sections,
    verb: wordOf("Save"),
    tools: onlyCreates(page) ? [] : [element("a", { href: addressOf(page) }, wordOf("Cancel"))],
    submit: async (values) => showSaved(page, await call("POST", page.path, values)),
  }),
];

/** A question before something happens. The browser keeps the focus inside, and gives it back afterwards. */
const ask = async (question, fields, verb, submit) => {
  const dialog = element(
    "dialog",
    { "aria-label": question, onclose: () => dialog.remove() },
    element("h2", {}, question),
  );
  dialog.append(
    await formOf({
      app,
      fields,
      verb,
      renew: () => {
        dialog.close();
        draw();
      },
      tools: [element("button", { type: "button", onclick: () => dialog.close() }, wordOf("Cancel"))],
      submit: async (values) => {
        await submit(values);
        dialog.close();
        await draw();
      },
    }),
  );
  document.body.append(dialog);
  dialog.showModal();
};

/** Does an action with all the chosen items, or with none of them if the application refuses one. */
const startTogether = async (page, action, names, problem) => {
  const act = async (values) => {
    try {
      await call("POST", `${page.path}/${action.name}`, { ...values, ids: [...names.keys()] });
    } catch (error) {
      throw error instanceof Refused ? namedIn(error, names) : error;
    }
    say(wordOf("{action}: done", { action: action.label }));
  };
  problem.textContent = "";
  if (action.fields || action.confirm) {
    const question = `${action.confirm ?? action.label} (${names.size})`;
    return ask(question, action.fields ?? [], action.label, (values) => act(action.fields && values));
  }
  try {
    await act();
    return await draw();
  } catch (error) {
    if (!(error instanceof Refused)) throw error;
    problem.replaceChildren(...complaint(error, draw).filter(Boolean));
  }
};

/** The refusal of one item among several, with the name that the list shows in the place of its id. */
const namedIn = (refused, names) => {
  const [id, name] = [...names].find(([one]) => refused.message.startsWith(`Item ${one}: `)) ?? [];
  if (id === undefined) return refused;
  return new Refused(`${name}${refused.message.slice(`Item ${id}`.length)}`, refused.errors, refused.status);
};

const drawItem = async (page, id) => {
  const path = `${page.path}/${encodeURIComponent(id)}`,
    [item, tag, canKeep] = await tagged(path),
    text = textsOf(app);
  /** The application compares the tag, so nobody overwrites what they have not seen. */
  const change = (method, address, values) => call(method, address, values, page.versioned ? tag : undefined);
  const problem = element("p", { class: "problem", role: "alert" });
  const act = async (action, values) => {
    await change("POST", `${path}/${action.name}`, values);
    say(wordOf("{action}: done", { action: action.label }));
  };
  const start = async (action) => {
    problem.textContent = "";
    if (action.fields || action.confirm) {
      const submit = (values) => act(action, action.fields && values);
      return ask(action.confirm ?? action.label, action.fields ?? [], action.label, submit);
    }
    try {
      await act(action);
      return await draw();
    } catch (error) {
      if (!(error instanceof Refused)) throw error;
      problem.replaceChildren(...complaint(error, draw).filter(Boolean));
    }
  };
  const question = wordOf("Delete this {item}?", { item: inSentenceOf(page.item) });
  const remove = () =>
    ask(question, [], wordOf("Delete"), async () => {
      await change("DELETE", path);
      say(wordOf("Deleted"));
      history.replaceState(null, "", addressOf(page));
    });
  // Only what the state allows is offered. The application decides all the same.
  const actions = page.actions.filter((action) => action.onItem && action.from.includes(item[page.state]));
  const editable = has(page, "update") ? page.fields.filter((field) => !field.readOnly && canEnter(field)) : [];
  const fixed = page.fields.filter((field) => !editable.includes(field));
  // Saving replaces the whole item, so what this page cannot offer goes back as it was.
  const kept = Object.fromEntries(
    fixed.filter((field) => !field.readOnly && field.name in item).map((field) => [field.name, item[field.name]]),
  );
  const factOf = async (field) => {
    const value = item[field.name];
    const isTable = field.fields && value?.length > 0;
    return [field.label, isTable ? await tableOf(field, value, text) : await text(field, value)];
  };
  const shownFixed = fixed.filter((field) => isShown(field, (name) => item[name]));
  // With a form, what cannot be changed stands in the form's sections, beside what can.
  const inForm = editable.length > 0 && page.sections !== undefined;
  const beside = inForm
    ? await Promise.all(shownFixed.map(async (field) => ({ field, shown: factsOf([await factOf(field)]) })))
    : [];
  const groups = await Promise.all(
    groupsOf(page.sections, inForm ? [] : shownFixed).map(async ({ title, fields }) => [
      title,
      await Promise.all(fields.map(factOf)),
    ]),
  );
  const facts = [
    ...(has(page, "list") ? [] : [factsOf([[wordOf("Id"), id]])]),
    ...groups.map(([title, shown]) =>
      title === undefined ? factsOf(shown) : element("section", {}, element("h2", {}, title), factsOf(shown)),
    ),
  ];
  return [
    top(
      page.item,
      element(
        "a",
        { href: addressOf(page) },
        has(page, "list") ? wordOf("Back to the list") : wordOf("Open another one"),
      ),
    ),
    ...facts,
    ...partsOf(app, page, item),
    editable.length > 0 &&
      (await formOf({
        app,
        fields: editable,
        sections: page.sections,
        beside,
        values: item,
        verb: wordOf("Save"),
        renew: draw,
        submit: async (values) => {
          if (!canKeep) {
            throw new Refused(wordOf("This browser would round the long numbers here. Please update it to save."));
          }
          await change("PUT", path, { ...kept, ...values });
          say(wordOf("Saved"));
          await draw();
        },
      })),
    problem,
    element(
      "div",
      { class: "tools" },
      actions.map((action) => element("button", { class: "main", onclick: () => start(action) }, action.label)),
      has(page, "delete") && element("button", { onclick: remove }, wordOf("Delete")),
    ),
    ...(await listsBelow({ app, page, id, shownPages, addressOf })),
  ];
};

/** Sent as a request of this page, because a link could be followed from anywhere. */
const signOut = async () => {
  const answer = await fetch("../sign-out", { method: "POST" });
  location.assign(answer.headers.get("Location") ?? location.pathname);
};
const drawPerson = () =>
  who.name
    ? [element("span", {}, who.name), who.signIn && element("button", { onclick: signOut }, wordOf("Sign out"))]
    : [signIn()];

const notForThisPerson = () =>
  who.name ? new Refused(wordOf("There is nothing here for {name}", { name: who.name }))
    : new Refused(wordOf("Sign in first"), [], 401);

const pageAt = (address) =>
  app.pages
    .filter((page) => address === page.path || address.startsWith(`${page.path}/`))
    .sort((a, b) => b.path.length - a.path.length)[0];

/** A page of text, or the start page, which ui.yaml names. */
const textAt = (address) => app.texts?.find((text) => text.path === address);
const isStart = (address) => app.start !== undefined && (address === "" || address === "/");

/** The start page first, then the pages of the resources, then the pages of text. */
const menuOf = (address, page) => [
  app.start && element("a", { href: "#/", "aria-current": isStart(address) && "page" }, app.start.title),
  ...inMenu.map((one) => element("a", { href: addressOf(one), "aria-current": one === page && "page" }, one.title)),
  ...(app.texts ?? []).map((text) =>
    element("a", { href: `#${text.path}`, "aria-current": text.path === address && "page" }, text.title),
  ),
];

/** What the address shows. */
const drawnOf = ({ text, address, page, rest, query }) => {
  if (text) return drawText(text);
  if (isStart(address)) return drawStart({ app, shownPages, addressOf });
  if (rest === NEW) return drawNew(page);
  if (rest) return drawItem(page, decodeURIComponent(rest));
  if (onlyCreates(page)) return drawNew(page);
  return has(page, "list") ? drawList(page, query) : drawEntrance(page);
};

let drawing = 0;
/** Puts something on the page. Whatever was being drawn before comes too late. */
function show(drawn) {
  drawing += 1;
  main.replaceChildren(...drawn.filter(Boolean));
  document.title = `${main.querySelector("h1").textContent} · ${app.title}`;
  main.querySelector("h1").focus();
}

async function draw() {
  const mine = (drawing += 1),
    [address, query] = location.hash.slice(1).split("?");
  const page = pageAt(address) ?? inMenu[0] ?? shownPages[0] ?? app.pages[0],
    rest = address.slice(page.path.length + 1);
  const text = textAt(address),
    isOwn = text !== undefined || isStart(address);
  person.replaceChildren(...drawPerson().filter(Boolean));
  menu.replaceChildren(...menuOf(address, !isOwn && page).filter(Boolean));
  let drawn;
  try {
    if (!isOwn && (!shownPages.includes(page) || (rest === NEW && !has(page, "create")))) throw notForThisPerson();
    drawn = await drawnOf({ text, address, page, rest, query });
  } catch (error) {
    if (!(error instanceof Refused)) throw error;
    drawn = [
      top(page.title, shownPages.includes(page) && element("a", { href: addressOf(page) }, wordOf("Back"))),
      element("p", { class: "problem", role: "alert" }, complaint(error)),
    ];
  }
  if (mine !== drawing) return; // the person has gone on in the meantime
  show(drawn);
}

title.textContent = app.title;
await takeOwn(app, title);
addEventListener("hashchange", draw);
// The notice belongs to what was done before.
addEventListener(
  "submit",
  () => {
    notice.textContent = "";
  },
  { capture: true },
);
await draw();
