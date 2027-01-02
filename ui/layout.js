// How the view arranges an item: sections of fields, badges with a tone, and fields that show only for some values.
// Also the words of a choice's values. It changes only what is shown; the application decides all the same.

/** The words that the view gives a value of a choice, or its own text. */
export const wordsOfValue = (field, value) =>
  field.values && Object.hasOwn(field.values, value) ? field.values[value] : String(value);

/** The value as a badge, if its field gives the value a tone. */
export const tonedOf = (field, value, text) => {
  const tone = typeof value === "string" ? field.tones?.[value] : undefined;
  if (tone === undefined) return text;
  const badge = document.createElement("span");
  badge.className = `badge tone-${tone}`;
  badge.append(text);
  return badge;
};

/** Whether a field shows, given the values that the other fields hold now. */
export const isShown = (field, valueOf) =>
  Object.entries(field.when ?? {}).every(([other, values]) => values.includes(valueOf(other)));

/**
 * The fields in the groups of the sections, in their order; the fields that no section names follow in a last group
 * without a title. Without sections, one group without a title.
 */
export const groupsOf = (sections, fields) => {
  const byName = new Map(fields.map((field) => [field.name, field]));
  const groups = (sections ?? []).map(({ title, fields: names }) => ({
    title,
    fields: names.filter((name) => byName.has(name)).map((name) => byName.get(name)),
  }));
  const placed = new Set(groups.flatMap((group) => group.fields));
  groups.push({ title: undefined, fields: fields.filter((field) => !placed.has(field)) });
  return groups.filter((group) => group.fields.length > 0);
};

/** Hides each part whose field does not show for the values of the form now, and again after every change. */
export const followWhen = (form, parts, givenOf) => {
  const byName = new Map(parts.map((part) => [part.field.name, part]));
  const valueOf = (name) => {
    const part = byName.get(name);
    if (!part) return givenOf(name);
    try {
      return part.value();
    } catch {
      return undefined;
    }
  };
  const follow = () => {
    for (const part of parts) if (part.field.when) part.shown.hidden = !isShown(part.field, valueOf);
  };
  form.addEventListener("input", follow);
  form.addEventListener("change", follow);
  follow();
};

/** Leaves out of a page what the application does not tell this person, also as a way to find or sort items. */
export const hideUnseen = (page, unseen) => {
  if (unseen.length === 0) return;
  const isSeen = (name) => !unseen.includes(name);
  page.fields = page.fields.filter(({ name }) => isSeen(name));
  // Without any other property the id still leads to the item.
  page.list = page.list.some(isSeen) ? page.list.filter(isSeen) : ["id"];
  page.search = page.search.filter(({ name }) => isSeen(name)).flatMap((field) => sortOf(field, isSeen));
};

const sortOf = (field, isSeen) => {
  if (field.name !== "sort" || !field.schema.enum) return [field];
  const values = field.schema.enum.filter((value) => isSeen(value.replace(/^-/, "")));
  return values.length > 0 ? [{ ...field, schema: { ...field.schema, enum: values } }] : [];
};
